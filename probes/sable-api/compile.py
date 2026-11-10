#!/usr/bin/env python3
"""Run the isolated API compile with an explicit, previously verified Linux JDK/Gradle."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import sys
from urllib.parse import urlsplit


def proxy_arguments(environment):
    """Use the current authorized HTTP proxy, never a saved endpoint or credentials."""
    value = environment.get("HTTPS_PROXY") or environment.get("https_proxy")
    if not value:
        raise ValueError("--proxy-from-env requires HTTPS_PROXY or https_proxy")
    try:
        proxy = urlsplit(value)
        port = 80 if proxy.port is None else proxy.port
        valid = (
            proxy.scheme == "http" and proxy.hostname
            and proxy.username is None and proxy.password is None
            and proxy.path in ("", "/") and not proxy.query and not proxy.fragment
            and not any(character.isspace() for character in value)
            and 1 <= port <= 65535
        )
    except ValueError:
        valid = False
    if not valid:
        # Do not echo a URL that could contain credentials.
        raise ValueError("Use an http://host:port proxy without credentials, path, query or fragment")
    return [
        f"-D{scheme}.proxy{part}={value}"
        for scheme in ("http", "https")
        for part, value in (("Host", proxy.hostname), ("Port", port))
    ]


def build_command(args, environment):
    command = [str(args.gradle_home / "bin" / "gradle"),
               f"-Dorg.gradle.java.home={args.jdk_home}",
               f"-Porg.gradle.java.installations.paths={args.jdk_home}",
               "-Porg.gradle.java.installations.auto-detect=false",
               "-Porg.gradle.java.installations.auto-download=false"]
    if args.proxy_from_env:
        command.extend(proxy_arguments(environment))
    if args.trust_store:
        command.append(f"-Djavax.net.ssl.trustStore={args.trust_store}")
    command.extend(["-p", str(Path(__file__).resolve().parent), "compileJava", "--no-daemon"])
    if args.offline:
        command.append("--offline")
    if args.info:
        command.append("--info")
    return command


def is_java_21(version):
    return re.fullmatch(r"javac 21(?:\.\d+)*(?:[-+][^\s]+)?\s*", version) is not None


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk-home", required=True, type=Path)
    parser.add_argument("--gradle-home", required=True, type=Path)
    parser.add_argument("--cache", required=True, type=Path)
    parser.add_argument("--proxy-from-env", action="store_true",
                        help="Pass the current HTTPS_PROXY to Gradle; overrides stale proxy system properties")
    parser.add_argument("--trust-store", type=Path,
                        help="Use an existing authorized Java trust store for this process only")
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--info", action="store_true")
    args = parser.parse_args(argv)
    for name in ("jdk_home", "gradle_home", "cache", "trust_store"):
        value = getattr(args, name)
        if value is not None:
            setattr(args, name, value.expanduser().resolve())
    if "," in str(args.jdk_home):
        parser.error("The JDK path cannot contain a comma (Gradle toolchain path separator)")
    for executable in (args.jdk_home / "bin" / "java", args.jdk_home / "bin" / "javac",
                       args.jdk_home / "bin" / "jar", args.gradle_home / "bin" / "gradle"):
        if not executable.is_file() or not os.access(executable, os.X_OK):
            parser.error(f"Missing executable: {executable}")
    if not (args.jdk_home / "lib" / "ct.sym").is_file():
        parser.error("A complete JDK 21 with lib/ct.sym is required")
    if not (args.gradle_home / "lib" / "gradle-core-9.2.1.jar").is_file():
        parser.error("Use the previously verified Gradle 9.2.1 distribution")
    if args.trust_store and not args.trust_store.is_file():
        parser.error("--trust-store must name an existing authorized Java trust store")
    environment = dict(os.environ)
    environment["JAVA_HOME"] = str(args.jdk_home)
    environment["GRADLE_USER_HOME"] = str(args.cache)
    environment["PATH"] = str(args.jdk_home / "bin") + os.pathsep + environment.get("PATH", "")
    try:
        command = build_command(args, environment)
    except ValueError as error:
        parser.error(str(error))
    try:
        version = subprocess.run([str(args.jdk_home / "bin" / "javac"), "-version"],
                                 env=environment, capture_output=True, text=True, check=False)
        if version.returncode or not is_java_21(version.stdout):
            parser.error("The selected javac must report Java 21")
        print("Compiling isolated Sable API signatures. This is not a mod startup or gameplay test.", flush=True)
        return subprocess.run(command, env=environment, check=False).returncode
    except OSError as error:
        print(f"Unable to start the selected build tool: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
