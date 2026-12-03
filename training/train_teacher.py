"""Train external teacher shards with ONLY explicitly exported authorized experiences."""
import argparse
import json
import math
import os
from pathlib import Path
import torch
import torch.distributed as dist
from teacher import Config, TeacherShard, objective

def read_rows(path):
    rows = []
    with open(path, encoding="utf-8") as f:
        for number, line in enumerate(f, 1):
            if not line.strip():
                continue
            obj = json.loads(line)
            if obj.get("authorized") is not True:
                raise ValueError(f"line {number}: authorization missing")
            for key, dim, lower, upper in (("state", 10, 0, 1), ("next_state", 10, 0, 1), ("motor", 3, -1, 1)):
                val = obj[key]
                if len(val) != dim or any(not isinstance(v, (int, float)) or not math.isfinite(v) or not lower <= v <= upper for v in val):
                    raise ValueError(f"line {number}: invalid {key}")
            if type(obj["action"]) is not int or not 0 <= obj["action"] < 8 or not -1 <= obj["reward"] <= 1:
                raise ValueError(f"line {number}: invalid action/reward")
            if type(obj["is_movement"]) is not bool:
                raise ValueError(f"line {number}: invalid movement flag")
            rows.append(obj)
    if len(rows) < 12:
        raise ValueError("at least 12 actual comparable transitions required")
    return rows

def main():
    p = argparse.ArgumentParser()
    p.add_argument("experiences")
    p.add_argument("--output", required=True)
    p.add_argument("--epochs", type=int, default=1)
    p.add_argument("--batch", type=int, default=4)
    p.add_argument("--max-models-per-rank", type=int, default=2)
    p.add_argument("--reduced", action="store_true", help="development topology, not the dense target")
    args = p.parse_args()
    world = int(os.environ.get("WORLD_SIZE", "1"))
    rank = int(os.environ.get("RANK", "0"))
    local = int(os.environ.get("LOCAL_RANK", "0"))
    device = torch.device("cuda", local) if torch.cuda.is_available() else torch.device("cpu")
    c = Config(latent=64, width=32, hidden=2, intermediate=4, attention=4) if args.reduced else Config()
    if not args.reduced and device.type != "cuda":
        raise RuntimeError("full dense teacher requires distributed accelerator infrastructure")
    ids = list(range(rank, c.networks, world))
    if not args.reduced and len(ids) > args.max_models_per_rank:
        raise RuntimeError(f"rank owns {len(ids)} dense models; increase ranks or explicitly budget accelerator memory")
    rows = read_rows(args.experiences)
    if len(rows) < args.batch or args.batch < 1 or args.epochs < 1:
        raise ValueError("invalid batch or epochs")
    if world > 1:
        dist.init_process_group("nccl" if device.type == "cuda" else "gloo")
    if device.type == "cuda":
        torch.cuda.set_device(device)
    torch.manual_seed(614)
    model = TeacherShard(c, ids).to(device)
    # Shared fusion is identically initialized on all ranks; confirm by broadcast.
    if dist.is_initialized():
        for param in model.fusion.parameters():
            dist.broadcast(param.data, 0)
    optimizer = torch.optim.AdamW(model.parameters(), lr=2e-4)
    out = Path(args.output)
    out.mkdir(parents=True, exist_ok=True)
    for epoch in range(args.epochs):
        for off in range(0, len(rows), args.batch):
            selected = rows[off:off+args.batch]
            batch = {key: torch.as_tensor([r[key] for r in selected], device=device,
                dtype=torch.long if key == "action" else torch.bool if key == "is_movement" else torch.float32)
                for key in ("state", "next_state", "action", "reward", "motor", "is_movement")}
            optimizer.zero_grad(set_to_none=True)
            pred = model(batch["state"], batch["action"], batch["motor"])
            loss = objective(pred, batch)
            if not torch.isfinite(loss):
                raise RuntimeError("non-finite loss")
            (loss / world).backward()
            if dist.is_initialized():
                for param in model.fusion.parameters():
                    if param.grad is None:
                        param.grad = torch.zeros_like(param)
                    dist.all_reduce(param.grad)
            torch.nn.utils.clip_grad_norm_(model.fusion.parameters(), 1.)
            torch.nn.utils.clip_grad_norm_(model.bank.parameters(), 1.)
            optimizer.step()
            if rank == 0:
                print(f"epoch={epoch} offset={off} loss={loss.item():.6f}", flush=True)
    torch.save({"config": vars(c), "ids": ids, "weights": model.state_dict()}, out / f"rank-{rank:04d}.pt")
    if dist.is_initialized():
        dist.barrier()
        dist.destroy_process_group()

if __name__ == "__main__":
    main()
