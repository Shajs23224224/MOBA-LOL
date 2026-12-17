"""Regression guard for the Android menu path, not a physical touch test."""
from pathlib import Path
import subprocess
import tempfile
from xml.etree import ElementTree
root = Path(__file__).resolve().parents[1] / "app/src/main"
source = (root / "java/org/aion/mobile/AgentService.java").read_text()
def section(start, end):
    return source.split(start, 1)[1].split(end, 1)[0]
badge = section("private void showBadge()", "static boolean running()")
assert 'view.setText("Detener AION")' in badge
assert 'motionTrace.summary()' not in badge
report = section("private void report(", "private String assessment()")
assert 'badge.setText("Detener AION · "+detail)' in report
assert 'TouchGeometry.lobbyAllowed' in source and 'TouchGeometry.compatible' in source
assert 'TouchGeometry.freshMenu(move,SystemClock.uptimeMillis()-lastCapture)' in source
assert 'gestureBackend.directSwipe()' in source
menu = section("private void actLobby(", "private void failedLobbyGesture(")
assert 'watch("gesto menú"' in menu
assert 'lobby.completed(move,SystemClock.uptimeMillis())' in menu
assert 'done(operation,session)' in menu and 'later(120)' in menu
assert 'gestureBackend' not in menu and 'sendAction(' not in menu
assert 'failedLobbyGesture(session)' in menu
failure = section("private void failedLobbyGesture(", "private boolean retainSafe(")
assert 'gestureBackend' not in failure and 'motionTrace.failed()' not in failure
decision = section("private void decideFrame(", "private void frame(")
assert 'if(gameplay)compatibleGestures=!gestureBackend.continuous()' in decision
assert 'if(menu!=null){actLobby(menu);return;}' in decision
xml = ElementTree.parse(root / "res/xml/agent_service.xml").getroot()
ns = "{http://schemas.android.com/apk/res/android}"
assert xml.get(ns+"accessibilityEventTypes") == "typeWindowStateChanged"
assert xml.get(ns+"canPerformGestures") == "true"
assert xml.get(ns+"accessibilityFlags") is None
print("Lobby Android integration: compact overlay, original event configuration, independent menu taps and callback ownership OK")

for method, next_method in (
    ("private void processFrame(", "private void handleFrame("),
    ("private void handleFrame(", "private void readLobby("),
):
    frame = section(method, next_method)
    assert "if(!focused()){copy.recycle();awaitClientFocus();return;}" in frame
focus = section("private void awaitClientFocus()", "private void collect(")
assert all(part in focus for part in ("operations.cancel()", "clearPrefetch()", "releaseStick()", "later(120)"))
assert "dispatchGesture(" not in focus
hud = (root / "java/org/aion/mobile/HudVision.java").read_text()
early = hud.split("if(!early.isEmpty())", 1)[1].split("return null;", 1)[0]
assert "out.clear()" not in early and "out.addAll(early)" in early
assert "if(stick==null)stick=v.mobileStickAnchor();" in hud
assert "stick=anchor" not in hud
print("Movement integration: frame retries after focus loss and visual joystick has priority")

# Recovery must retain true capture age and keep optional inference out of the retry cycle.
refresh = section("private void requestFreshFrame(", "private void act(")
assert "clearPrefetch()" in refresh and "visionRecoveryUntil=now+1700" in refresh
assert "lastCapture=" not in refresh
assert "MotorIntent.renewalBudget" in refresh
assert "SystemClock.uptimeMillis()<visionRecoveryUntil" in source
assert 'if(m.name().equals("Sondear HUD sin mapa"))feedback=Math.min(420,feedback);' in source
assert "else if(sent&&stick&&Build.VERSION.SDK_INT>=30)" in source
print("Fresh-frame recovery: stale age preserved, optional inference paused, fallback movement bounded")

handle = section("private void handleFrame(", "private void readLobby(")
assert 'if(LobbyPolicy.dismissControl(controls,frameWidth,frameHeight)!=null)' in handle
assert handle.index('dismissControl') < handle.index('readLobby(copy,controls,session)')
assert 'copy.recycle();decide(controls);return;' in handle
assert 'now-lastCapture>3500' in decision
print("Popup integration: confirmed close prioritised ahead of OCR and battle decision")

# A finite safe startup drag has two dispatches but exactly one watchdog and
# one terminal completion; Android rejection still uses the compatible backend.
motor=source[source.index("private void sendAction("):]
assert "gestureBackend.stagedProbe()" in motor
assert "new GestureDescription.StrokeDescription(path,0,ramp,true)" in motor
assert "first.continueStroke(steady,0,remaining,false)" in motor
assert "dispatchGesture(gesture,callback,ui)" in motor
assert "dispatchGesture(new GestureDescription.Builder().addStroke(continuation).build(),terminal,ui)" in motor
assert "HudVision.add(copy,controls,reader,startup)" in source
assert "MiniMapVision.safeSpawn(map)" in hud and "LobbyPolicy.dismissControl(out" in hud
print("Startup: verified spawn fast path, staged joystick, callback ownership and fallback")

mobile = root / "java/org/aion/mobile"
session = (mobile / "SessionActivity.java").read_text()
assert "Settings.ACTION_ACCESSIBILITY_SETTINGS" in session and "Settings.Secure.put" not in session
assert "box.addView(connection)" in session and "requestActivation(true)" in session
assert "activation.cancel()" in session.split("void onPause()", 1)[1]
confirm = session.split('setPositiveButton("Tengo autorización"', 1)[1]
assert session.count("service.begin(") == 1
assert confirm.index("readAccess()") < confirm.index("service.begin(") < confirm.index("startActivity(game)")
assert "if(instance==this)" in section("public boolean onUnbind(", "void begin(")
with tempfile.TemporaryDirectory() as out:
    subprocess.run(["javac", "-d", out, mobile / "SessionActivation.java",
                    Path(__file__).with_name("SessionActivationProbe.java")], check=True)
    subprocess.run(["java", "-cp", out, "org.aion.mobile.SessionActivationProbe"], check=True)
