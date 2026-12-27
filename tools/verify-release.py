#!/usr/bin/env python3
"""Check local Reapwright release files and any matching local Git tag. Never push or tag."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
from xml.etree import ElementTree
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()


def verify(args):
    pom = ElementTree.parse(ROOT / "pom.xml")
    version = pom.findtext("{*}version")
    paper = pom.findtext("{*}properties/{*}paper.version")
    require(re.fullmatch(r"\d+\.\d+\.\d+(-beta\.[1-9]\d*)?", version), f"Unexpected version {version}")
    beta = "-beta." in version
    channel = "beta" if beta else "main"
    tag = f"release-{version}"
    if args.tag:
        require(args.tag == tag, f"Expected tag {tag}, received {args.tag}")
    if (ROOT / ".git").exists():
        branch = git("branch", "--show-current")
        require(not branch or branch == channel, f"Version {version} belongs on {channel}, found {branch}")
        require(not git("status", "--porcelain"), "Commit the reviewed files before checking a release")
        if git("tag", "--list", tag):
            require(git("rev-parse", f"refs/tags/{tag}^{{commit}}") == git("rev-parse", "HEAD"),
                    f"{tag} points to another commit")
        print(f"Source {git('rev-parse', 'HEAD')}")
    jar = ROOT / "target" / f"reapwright-{version}.jar"
    require(jar.is_file(), f"Missing {jar.name}. Run mvn clean verify first")
    readme = (ROOT / "README.md").read_text(encoding="utf-8")
    notes = f"RELEASE-NOTES-{version}.md"
    require(jar.name in readme and notes in readme and (ROOT / notes).is_file(), "Check README and release notes")
    with ZipFile(jar) as archive:
        names = set(archive.namelist())
        require(len(names) == len(archive.infolist()) and archive.testzip() is None, "Duplicate or corrupt JAR entries")
        resources = ROOT / "src/main/resources"
        for resource in resources.rglob("*"):
            if not resource.is_file():
                continue
            entry = resource.relative_to(resources).as_posix()
            expected = resource.read_bytes()
            if entry == "plugin.yml" or resource.match("config*.yml"):
                expected = expected.replace(b"${project.version}", version.encode())
            require(entry in names and archive.read(entry) == expected, f"Stale or missing resource {entry}")
        descriptor = archive.read("plugin.yml").decode()
        require(f"version: '{version}'" in descriptor.splitlines(), "plugin.yml version differs from Maven")
        api = paper.split(".build.")[0]
        require(f"api-version: '{api}'" in descriptor.splitlines(), "Paper target mismatch")
        require(archive.read("META-INF/maven/com.iruixos/reapwright/pom.xml") == (ROOT / "pom.xml").read_bytes(),
                "Packaged POM differs from the source POM")
        require("com/iruixos/reapwright/ReapwrightPlugin.class" in names and "META-INF/LICENSE" in names,
                "Missing plugin entry point or license")
        require(not any("/check/" in n or n.endswith("Test.class") for n in names), "Test code in plugin")
        for cfg in (ROOT / "src/main/resources").glob("config*.yml"):
            lines = archive.read(cfg.name).decode().splitlines()
            require(lines[:2] == [f"# Created by Reapwright: {version}", f"# Last modified by Reapwright: {version}"],
                    f"Wrong version comments in {cfg.name}")
        for entry in ("config-landscaping.yml", "com/iruixos/reapwright/landscaping/Landscaping.class",
                      "migration/landscaping-loot-dev3.yml"):
            require((entry in names) == beta, f"Wrong channel content for {entry}")
        require(("landscaping" in descriptor.lower()) == beta, "Wrong commands or permissions for channel")
        if beta:
            config = archive.read("config-landscaping.yml").decode()
            require("enabled: false" in config.splitlines(), "Landscaping must be opt-in on beta")
        else:
            require(not any("landscap" in n.lower() for n in names), "Unexpected beta files on main")
            require(not any(b"landscaping" in archive.read(n).lower() for n in names if n.endswith(".class")),
                    "Main still references Landscaping code or data files")
    print(f"{channel} · {tag} · Paper {paper}")
    print(f"{hashlib.sha256(jar.read_bytes()).hexdigest()}  {jar.name}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", help="proposed release tag, e.g. release-2.4.3")
    verify(parser.parse_args())
