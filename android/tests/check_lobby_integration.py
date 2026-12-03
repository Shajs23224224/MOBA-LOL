"""Regression guard for the Android menu path, not a physical touch test."""
from pathlib import Path
from xml.etree import ElementTree
root = Path(__file__).resolve().parents[1] / "app/src/main"
source = (root / "java/org/aion/mobile/AgentService.java").read_text()
def section(start, end):
    return source.split(start, 1)[1].split(end, 1)[0]
badge = section("private void showBadge()", "static boolean running()")
assert 'view.setText("Detener AION")' in badge
assert 'motionTrace.summary()' not in badge
report = section("private void report(", "private String assessment()")
assert 'badge.setText("Detener AION")' in report
menu = section("private void actLobby(", "private void failedLobbyGesture(")
assert 'watch("gesto menú"' in menu
assert 'lobby.completed(move,SystemClock.uptimeMillis())' in menu
assert 'done(operation,session)' in menu and 'later(350)' in menu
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
