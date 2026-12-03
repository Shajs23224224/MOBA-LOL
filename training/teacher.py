"""Dense external teacher. Do not instantiate the full catalog on Android.

Requires torch >= 2.3. All ranks process the same observed batch; each owns its
partition of the expert bank. Sparse execution routes two MoE experts and five
role/encoder modules per sample. The modality mask explicitly excludes absent
modalities rather than inventing sensory observations.
"""
from dataclasses import dataclass
import torch
from torch import nn
import torch.nn.functional as F
import torch.distributed as dist
from torch.distributed.nn import functional as dist_nn

HEADS = {
    "policy": 8, "direction": 2, "distance": 1, "duration": 1,
    "target": 16, "ability": 8, "purchase": 8, "retreat": 1,
    "mission": 8, "phase": 4, "reward": 1, "value": 1,
    "danger": 1, "transition": 10, "confidence": 1, "termination": 1,
}

@dataclass(frozen=True)
class Config:
    latent: int = 4096
    width: int = 2048
    hidden: int = 16
    intermediate: int = 32
    attention: int = 32
    experts: int = 128
    roles: int = 160
    encoders: int = 101

    @property
    def networks(self):
        return self.experts + self.roles * 4 + self.encoders

    def parameter_lower_bound(self):
        return self.networks * (self.hidden - 1 + self.intermediate) * self.width**2

class Network(nn.Module):
    """Independent 16-layer hidden stack, 32 residual intermediate layers, 16 heads."""
    def __init__(self, c):
        super().__init__()
        if c.intermediate % c.hidden:
            raise ValueError("intermediate layers must divide the hidden stack")
        self.per_hidden = c.intermediate // c.hidden
        self.hidden = nn.ModuleList(nn.Linear(c.latent if i == 0 else c.width, c.width)
                                   for i in range(c.hidden))
        self.intermediate = nn.ModuleList(nn.Linear(c.width, c.width)
                                         for _ in range(c.intermediate))
        self.norms = nn.ModuleList(nn.LayerNorm(c.width) for _ in range(c.hidden))
        self.heads = nn.ModuleDict({key: nn.Linear(c.width, dim) for key, dim in HEADS.items()})

    def forward(self, x):
        for i, (layer, norm) in enumerate(zip(self.hidden, self.norms)):
            x = F.gelu(layer(x))
            for j in range(self.per_hidden):
                x = x + F.gelu(self.intermediate[i * self.per_hidden + j](x)) / self.per_hidden
            x = norm(x)
        return {key: head(x) for key, head in self.heads.items()}

class Fusion(nn.Module):
    """CNN visual/audio, text embeddings, graph message passing and masked attention."""
    def __init__(self, c):
        super().__init__()
        self.state = nn.Linear(21, c.latent)
        self.image = nn.Sequential(nn.Conv2d(3, 32, 5, stride=2, padding=2), nn.GELU(),
            nn.Conv2d(32, 64, 3, stride=2, padding=1), nn.GELU(),
            nn.AdaptiveAvgPool2d(1), nn.Flatten(), nn.Linear(64, c.latent))
        self.sound = nn.Sequential(nn.Conv1d(1, 32, 9, stride=4, padding=4), nn.GELU(),
            nn.Conv1d(32, 64, 5, stride=2, padding=2), nn.GELU(),
            nn.AdaptiveAvgPool1d(1), nn.Flatten(), nn.Linear(64, c.latent))
        self.text = nn.Embedding(4096, 128, padding_idx=0)
        self.text_proj = nn.Linear(128, c.latent)
        self.graph_self = nn.Linear(10, 128)
        self.graph_msg = nn.Linear(128, 128)
        self.graph_proj = nn.Linear(128, c.latent)
        self.modality = nn.Parameter(torch.zeros(5, c.latent))
        self.attention = nn.TransformerEncoderLayer(c.latent, c.attention,
            dim_feedforward=c.latent * 2, dropout=0.0, batch_first=True, norm_first=True)
        self.router = nn.Linear(c.latent, c.experts)

    def forward(self, state, action, motor, image=None, audio=None, text=None,
                nodes=None, adjacency=None, available=None):
        candidate = F.one_hot(action, 8).to(state.dtype)
        base = self.state(torch.cat((state, candidate, motor), dim=-1))
        if available is None:
            available = torch.tensor([True, image is not None, audio is not None,
                    text is not None, nodes is not None], device=state.device).expand(len(state), -1)
        if available.shape != (len(state), 5) or not available[:, 0].all():
            raise ValueError("invalid modality mask")
        zero = torch.zeros_like(base)
        visual = zero if image is None else self.image(image)
        acoustic = zero if audio is None else self.sound(audio)
        if text is None:
            linguistic = zero
        else:
            mask = text.ne(0).unsqueeze(-1)
            linguistic = self.text_proj((self.text(text) * mask).sum(1) / mask.sum(1).clamp_min(1))
        if nodes is None:
            spatial = zero
        else:
            if adjacency is None:
                raise ValueError("graph nodes require adjacency")
            h = F.gelu(self.graph_self(nodes))
            normalized = adjacency / adjacency.sum(-1, keepdim=True).clamp_min(1)
            spatial = self.graph_proj(F.gelu(h + self.graph_msg(normalized @ h)).mean(1))
        supplied = (True, image is not None, audio is not None, text is not None, nodes is not None)
        for i, exists in enumerate(supplied):
            if not exists and available[:, i].any():
                raise ValueError("present mask without modality")
        tokens = torch.stack((base, visual, acoustic, linguistic, spatial), dim=1) + self.modality
        latent = self.attention(tokens, src_key_padding_mask=~available)[:, 0]
        return latent, self.router(latent)

class TeacherShard(nn.Module):
    def __init__(self, c, ids):
        super().__init__()
        self.c = c
        self.ids = tuple(ids)
        if len(set(self.ids)) != len(self.ids) or any(i < 0 or i >= c.networks for i in self.ids):
            raise ValueError("invalid shard ids")
        self.fusion = Fusion(c)
        self.bank = nn.ModuleDict({str(i): Network(c) for i in self.ids})

    def route(self, state, action, logits):
        c = self.c
        top, ids = torch.topk(logits, k=min(2, c.experts), dim=-1)
        weights = top.softmax(-1)
        # Roles are context specialists for 8 action families, 5 ranges and 4 health states.
        r = torch.where(state[:, 7] < .5, 0, (1 + (state[:, 0] * 4).long()).clamp(max=4))
        h = torch.where(state[:, 4] < .5, 0, (1 + (state[:, 1] * 3).long()).clamp(max=3))
        role = (action * 20 + r * 4 + h) % c.roles
        role_ids = c.experts + role[:, None] * 4 + torch.arange(4, device=state.device)
        enc = (state[:, 0] * 10).long().clamp(0, 9) * 10 + (state[:, 1] * 10).long().clamp(0, 9)
        enc = torch.where((state[:, 7] < .5) | (state[:, 4] < .5), 100, enc) % c.encoders
        enc += c.experts + 4 * c.roles
        return torch.cat((ids, role_ids, enc[:, None]), 1), torch.cat((
            weights, torch.full((len(state), 5), .25, device=state.device)), 1)

    def forward(self, state, action, motor, **modalities):
        latent, router = self.fusion(state, action, motor, **modalities)
        ids, weights = self.route(state, action, router)
        # Inactive modules are not evaluated. Use a differentiable zero on idle ranks.
        zero = latent[:, :1] * 0
        result = {key: zero.expand(-1, dim).clone() for key, dim in HEADS.items()}
        denom = zero.clone()
        for selected in ids.unique().tolist():
            if str(selected) not in self.bank:
                continue
            row_weight = (weights * ids.eq(selected)).sum(1)
            rows = row_weight.nonzero().flatten()
            output = self.bank[str(selected)](latent.index_select(0, rows))
            w = row_weight[rows, None]
            for key in result:
                result[key] = result[key].index_add(0, rows, w * output[key])
            denom = denom.index_add(0, rows, w)
        if dist.is_initialized():
            # All ranks see identical input, but own disjoint networks.
            denom = dist_nn.all_reduce(denom)
            result = {key: dist_nn.all_reduce(value) for key, value in result.items()}
        if (denom <= 0).any():
            raise RuntimeError("no selected expert in shard set")
        return {key: value / denom for key, value in result.items()}

def objective(pred, batch):
    """Only labels genuinely available in exported transitions are supervised."""
    r = batch["reward"]
    nxt = batch["next_state"]
    state = batch["state"]
    action = batch["action"]
    movement = batch["is_movement"]
    reward = pred["reward"].squeeze(-1).tanh()
    transition = pred["transition"].sigmoid()
    loss = F.mse_loss(reward, r) + F.mse_loss(transition, nxt)
    loss += .5 * F.mse_loss(pred["value"].squeeze(-1).tanh(), r)
    loss += .25 * F.mse_loss(pred["distance"].squeeze(-1).sigmoid(), nxt[:, 0])
    # Reward-weighted observed action imitation; PPO/SAC are separate on-device trainers.
    loss += .2 * (F.cross_entropy(pred["policy"], action, reduction="none") * (r + 1) / 2).mean()
    if movement.any():
        motor = batch["motor"][movement]
        loss += .3 * F.mse_loss(pred["direction"][movement].tanh(), motor[:, :2])
        loss += .2 * F.mse_loss(pred["duration"][movement, 0].tanh(), motor[:, 2])
    danger = ((state[:, 1] - nxt[:, 1]) > .05).float()
    loss += .2 * F.binary_cross_entropy_with_logits(pred["danger"].squeeze(-1), danger)
    error = (reward.detach() - r).abs().clamp(0, 1)
    loss += .1 * F.mse_loss(pred["confidence"].squeeze(-1).sigmoid(), 1-error)
    return loss
