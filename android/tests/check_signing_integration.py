"""Exercise the CI's publish guards without exposing or requiring a signing key."""
from pathlib import Path
import os
import subprocess
import tempfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[2]
workflow = (root / ".github/workflows/android.yml").read_text()
gradle = (root / "android/app/build.gradle").read_text()
manifest = ET.parse(root / "android/app/src/main/AndroidManifest.xml").getroot()
assert "applicationId 'org.aion.mobile'" in gradle
assert "applicationIdSuffix = '.test'" in gradle
assert "requireSigning &&" in gradle
assert manifest.find("application").get("{http://schemas.android.com/apk/res/android}label") == "${aionAppLabel}"

def shell(step, next_step):
    body = workflow.split(step, 1)[1].split(next_step, 1)[0].split("run: |\n", 1)[1]
    return "\n".join(line[10:] for line in body.splitlines() if line.startswith("          "))

build = shell("- name: Android compile and lint", "- name: Verify certificate")
verify = shell("- name: Verify certificate", "- uses: actions/upload-artifact@v4")
with tempfile.TemporaryDirectory() as tmp:
    p = Path(tmp)
    out = p / "android/app/build/outputs/apk/debug"
    out.mkdir(parents=True)
    (out / "app-debug.apk").write_bytes(b"mock")
    sdk = p / "sdk/build-tools/35.0.0"
    sdk.mkdir(parents=True)
    def stub(path, code):
        path.write_text("#!/bin/bash\nset -e\n" + code)
        path.chmod(0o700)
    stub(p / "gradle", 'test -z "${AION_SIGNING_KEY_B64:-}"; echo gradle-called >> "$RUNNER_TEMP/calls"')
    stub(sdk / "aapt", 'printf "package: name=\x27%s\x27 versionCode=\x274700\x27\\n" "$TEST_PACKAGE"')
    stub(sdk / "apksigner", 'printf "Signer #1 certificate SHA-256 digest: %s\\n" "$TEST_CERT"')
    env = dict(os.environ, GITHUB_REF="refs/heads/aion-cals-0440", GITHUB_ENV=str(p/"env"),
               RUNNER_TEMP=tmp, ANDROID_HOME=str(p/"sdk"), PATH=tmp+":"+os.environ["PATH"],
               AION_SIGNING_KEY_B64="", AION_SIGNING_PASSWORD="")
    def run(code, **kwargs):
        return subprocess.run(["bash", "-euc", code], cwd=p, env={**env, **kwargs}, capture_output=True)
    assert run(build.replace("${{ inputs.test_only }}", "false")).returncode != 0
    assert not (p / "calls").exists(), "missing signing must never call Gradle"
    assert run(build.replace("${{ inputs.test_only }}", "true")).returncode == 0
    assert "AION_TEST_ONLY=true" in (p / "env").read_text()
    fp = "a" * 64
    assert run(verify, TEST_PACKAGE="org.aion.mobile", TEST_CERT=fp, AION_SIGNING_CERT_SHA256=fp).returncode == 0
    assert (out / "AION-debug.apk").exists()
    (out / "AION-debug.apk").unlink()
    assert run(verify, TEST_PACKAGE="org.aion.mobile", TEST_CERT="b"*64, AION_SIGNING_CERT_SHA256=fp).returncode != 0
    assert not (out / "AION-debug.apk").exists()
    assert run(verify, AION_TEST_ONLY="true", TEST_PACKAGE="org.aion.mobile").returncode != 0
    assert run(verify, AION_TEST_ONLY="true", TEST_PACKAGE="org.aion.mobile.test").returncode == 0
    assert (out / "AION-isolated-TEST-debug.apk").exists()
print("Signing guard: missing key blocks official builds; wrong certificate/package rejected; isolated TEST works")
