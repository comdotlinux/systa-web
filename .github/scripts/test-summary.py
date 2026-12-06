#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Turns JUnit XML files into a Markdown test report for the GitHub job summary.

Usage: test-summary.py "<title>" <junit-xml-file>...
One row per test class (or test file), and below it every test with its result and time.
"""
import html
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path


def group_of(case):
    if case.get("file"):  # node --test names the file, not a class
        return Path(case.get("file")).name
    return case.get("classname", "?").removeprefix("io.github.comdotlinux.")


def readable(name):
    # Gradle reports a_viewer_sees_the_values() for JUnit methods
    return name.removesuffix("()").replace("_", " ") if name.endswith("()") else name


def main(title, files):
    groups = defaultdict(list)
    for f in files:
        for case in ET.parse(f).getroot().iter("testcase"):
            problem = case.find("failure")
            if problem is None:
                problem = case.find("error")
            status = "failed" if problem is not None else "skipped" if case.find("skipped") is not None else "passed"
            message = "" if problem is None else (problem.get("message") or problem.text or "").strip()
            groups[group_of(case)].append((readable(case.get("name", "?")), status, float(case.get("time") or 0), message))

    cases = [c for g in groups.values() for c in g]
    count = lambda status, of=cases: sum(1 for c in of if c[1] == status)
    icon = {"passed": "✅", "failed": "❌", "skipped": "⏭️"}
    failed = count("failed")
    print(f"## {'❌' if failed else '✅'} {title}: {count('passed')} passed, {failed} failed, "
          f"{count('skipped')} skipped ({len(cases)} tests)\n")
    print("| | Test class | Tests | Passed | Failed | Skipped | Time |")
    print("|---|---|---:|---:|---:|---:|---:|")
    for name in sorted(groups, key=lambda n: (-count("failed", groups[n]), n)):
        g = groups[name]
        print(f"| {'❌' if count('failed', g) else '✅'} | `{name}` | {len(g)} | {count('passed', g)} | "
              f"{count('failed', g)} | {count('skipped', g)} | {sum(c[2] for c in g):.2f} s |")
    print()
    for name in sorted(groups, key=lambda n: (-count("failed", groups[n]), n)):
        g = groups[name]
        print(f"<details{' open' if count('failed', g) else ''}><summary>{html.escape(name)} ({len(g)})</summary>\n")
        for test, status, time, message in g:
            print(f"- {icon[status]} {html.escape(test)} <sub>{time:.3f} s</sub>")
            if message:
                print(f"  <pre>{html.escape(message[:1500])}</pre>")
        print("\n</details>\n")
    if not cases:
        print("No test results found.")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2:])
