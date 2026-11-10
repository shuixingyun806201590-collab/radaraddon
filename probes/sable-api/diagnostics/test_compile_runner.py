"""Offline tests for process-local build configuration; no Gradle or network calls."""
import argparse
import contextlib
import importlib.util
import io
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

MODULE_PATH = Path(__file__).resolve().parents[1] / "compile.py"
SPEC = importlib.util.spec_from_file_location("compile_runner", MODULE_PATH)
RUNNER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(RUNNER)


class CompileRunnerTest(unittest.TestCase):
    def test_current_https_proxy(self):
        self.assertEqual(RUNNER.proxy_arguments({"HTTPS_PROXY": "http://127.0.0.1:12345"}), [
            "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=12345",
            "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=12345"])

    def test_lowercase_fallback_and_default_port(self):
        self.assertIn("-Dhttps.proxyPort=80", RUNNER.proxy_arguments({"https_proxy": "http://proxy/"}))

    def test_missing_proxy(self):
        with self.assertRaises(ValueError):
            RUNNER.proxy_arguments({})

    def test_invalid_and_sensitive_urls_are_not_echoed(self):
        for value in ["https://proxy:80", "socks5://proxy:80", "http://user:secret@proxy:80",
                      "http://proxy/path", "http://proxy?secret", "http://proxy#secret",
                      "http://proxy:bad", "http://proxy:65536", "http://proxy:0", "http://pro xy:80"]:
            with self.subTest(value=value):
                with self.assertRaises(ValueError) as error:
                    RUNNER.proxy_arguments({"HTTPS_PROXY": value})
                self.assertNotIn(value, str(error.exception))
                self.assertNotIn("secret", str(error.exception))

    def test_explicit_settings_are_single_arguments_and_fixed_task(self):
        args = argparse.Namespace(jdk_home=Path("/task path/jdk"), gradle_home=Path("/task path/gradle"), proxy_from_env=True,
                                  trust_store=Path("/trust path/cacerts"), offline=True, info=True)
        env = {"HTTPS_PROXY": "http://proxy:1234", "GRADLE_OPTS": "-Dhttps.proxyHost=stale"}
        original = dict(env)
        command = RUNNER.build_command(args, env)
        self.assertEqual(command[0], "/task path/gradle/bin/gradle")
        self.assertIn("-Dhttps.proxyHost=proxy", command)
        self.assertIn("-Dorg.gradle.java.home=/task path/jdk", command)
        self.assertIn("-Porg.gradle.java.installations.paths=/task path/jdk", command)
        self.assertIn("-Porg.gradle.java.installations.auto-detect=false", command)
        self.assertIn("-Porg.gradle.java.installations.auto-download=false", command)
        self.assertIn("-Djavax.net.ssl.trustStore=/trust path/cacerts", command)
        self.assertEqual(command[-4:], ["compileJava", "--no-daemon", "--offline", "--info"])
        self.assertEqual(env, original)

    def test_no_implicit_proxy_or_trust_store_change(self):
        args = argparse.Namespace(jdk_home=Path("/jdk"), gradle_home=Path("/gradle"), proxy_from_env=False,
                                  trust_store=None, offline=False, info=False)
        command = RUNNER.build_command(args, {"HTTPS_PROXY": "http://user:secret@proxy"})
        self.assertFalse(any("proxy" in arg or "trustStore" in arg for arg in command))

    def test_java_21_versions(self):
        for version in ("javac 21", "javac 21.0.13\n", "javac 21.0.1+12", "javac 21-ea"):
            self.assertTrue(RUNNER.is_java_21(version), version)
        for version in ("javac 17.0.1", "javac 22", "javac 210", "unexpected output"):
            self.assertFalse(RUNNER.is_java_21(version), version)


class CompileRunnerMainTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        for name in ("jdk/bin/java", "jdk/bin/javac", "jdk/bin/jar", "jdk/lib/ct.sym",
                     "gradle/bin/gradle", "gradle/lib/gradle-core-9.2.1.jar"):
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("test fixture, never executed")
            path.chmod(0o700)
        self.argv = ["--jdk-home", str(self.root / "jdk"), "--gradle-home", str(self.root / "gradle"),
                     "--cache", str(self.root / "cache")]

    def test_process_environment_and_exit_code(self):
        original = {"PATH": "/base", "JAVA_HOME": "/old-jdk", "GRADLE_USER_HOME": "/old-cache"}
        results = [subprocess.CompletedProcess([], 0, "javac 21\n", ""), subprocess.CompletedProcess([], 7)]
        with patch.dict(RUNNER.os.environ, original, clear=True), patch.object(RUNNER.subprocess, "run", side_effect=results) as run:
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(RUNNER.main(self.argv), 7)
            self.assertEqual(dict(RUNNER.os.environ), original)
            self.assertEqual(run.call_args.kwargs["env"]["JAVA_HOME"], str(self.root / "jdk"))
            self.assertEqual(run.call_args.kwargs["env"]["GRADLE_USER_HOME"], str(self.root / "cache"))

    def test_missing_compiler_rejected_before_subprocess(self):
        (self.root / "jdk/bin/javac").unlink()
        with patch.object(RUNNER.subprocess, "run") as run, contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit) as error:
                RUNNER.main(self.argv)
            self.assertEqual(error.exception.code, 2)
            run.assert_not_called()
            self.assertFalse((self.root / "cache").exists())

    def test_wrong_version_never_starts_gradle(self):
        with patch.object(RUNNER.subprocess, "run", return_value=subprocess.CompletedProcess([], 0, "javac 17", "")) as run:
            with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
                RUNNER.main(self.argv)
            self.assertEqual(run.call_count, 1)

    def test_launch_failure_is_reported(self):
        with patch.object(RUNNER.subprocess, "run", side_effect=OSError("fixture launch failure")):
            with contextlib.redirect_stderr(io.StringIO()) as error:
                self.assertEqual(RUNNER.main(self.argv), 1)
            self.assertIn("Unable to start", error.getvalue())


if __name__ == "__main__":
    unittest.main()
