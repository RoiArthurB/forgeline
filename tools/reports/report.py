#!/usr/bin/env python3
"""Writes a workflow run's report in Markdown: its job summary, and the artifact Forgeline opens.

GitHub's API doesn't give a run's summary, so each workflow also keeps the same words as an artifact named for what it
reports (test-report, trending-report...): the app reads the Markdown an artifact holds.

    python3 tools/reports/report.py tests <title> <output.md> [--step "Name=outcome"]... <folder>...
    python3 tools/reports/report.py trending <output.md> <status file> <site folder> <publish outcome>

It only reads what the run left behind, and says so where that is missing: a report never fails a run, nor makes one
that failed look well.
"""

import datetime
import json
import os
import pathlib
import sys
import xml.etree.ElementTree as ET

MAX_FAILURES = 50
MAX_REASON = 1500
TOP = 10
FORGES = {"codeberg": "Codeberg", "gitlab": "GitLab", "gitea": "Gitea"}


def cell(text):
    """Words in a table's cell: on one line, and nothing in them Markdown or HTML."""
    text = " ".join(str(text).split())
    for mark in "\\`*_[]|~":
        text = text.replace(mark, "\\" + mark)
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def fenced(text):
    fence = "~~~" if "```" in text else "```"
    return f"{fence}\n{text.replace('~~~', '~ ~ ~') if fence == '~~~' else text}\n{fence}"


def module_of(path):
    """forge/github for forge/github/build/test-results/liveTest/TEST-x.xml."""
    parts = path.parts
    return "/".join(parts[: parts.index("build")]) if "build" in parts else str(path.parent)


def tests_report(title, steps, folders):
    modules, failures, unread = {}, [], []
    files = sorted({f for folder in folders for f in pathlib.Path(folder).rglob("TEST-*.xml")})
    for path in files:
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError:
            unread.append(path)
            continue
        counts = modules.setdefault(module_of(path), [0, 0, 0, 0.0])
        for case in root.iter("testcase"):
            failure = next((c for c in case if c.tag in ("failure", "error")), None)
            counts[0] += 1
            counts[1] += failure is not None
            counts[2] += case.find("skipped") is not None
            counts[3] += float(case.get("time") or 0)
            if failure is not None:
                reason = (failure.text or failure.get("message") or "").strip()
                failures.append((module_of(path), case.get("classname", "").rsplit(".", 1)[-1], case.get("name", ""), reason))

    ran, failed, skipped = (sum(c[i] for c in modules.values()) for i in range(3))
    failed_steps = [name for name, outcome in steps if outcome in ("failure", "cancelled")]
    out = [f"# {title}", ""]
    if not ran:
        out += ["**No test results.** The run stopped before its tests did; the job's log says why.", ""]
    elif failed:
        out += [f"**{failed} of {ran} tests failed**, {skipped} skipped.", ""]
    elif failed_steps:
        out += [f"**The run failed**, though none of the {ran} tests that reported did. {skipped} were skipped.", ""]
    else:
        out += [f"**All {ran - skipped} tests that ran passed**, {skipped} skipped.", ""]
    if steps:
        out += ["| Step | Outcome |", "|---|---|"]
        out += [f"| {cell(name)} | {cell(outcome or 'not reached')} |" for name, outcome in steps]
        out.append("")
    if modules:
        out += ["| Module | Tests | Failed | Skipped | Time |", "|---|---|---|---|---|"]
        for name, (count, bad, skip, seconds) in sorted(modules.items(), key=lambda m: (-m[1][1], m[0])):
            out.append(f"| {cell(name)} | {count} | {bad} | {skip} | {seconds:.1f} s |")
        out.append("")
    if failures:
        out += ["## Failures", ""]
        for module, suite, name, reason in failures[:MAX_FAILURES]:
            out += [f"### {cell(suite)}: {cell(name)}", "", cell(module), ""]
            if reason:
                out += [fenced(reason[:MAX_REASON].rstrip() + ("\n…" if len(reason) > MAX_REASON else "")), ""]
        if len(failures) > MAX_FAILURES:
            out += [f"And {len(failures) - MAX_FAILURES} more.", ""]
    if unread:
        out += [f"{len(unread)} result files couldn't be read: a test run was cut short.", ""]
    return "\n".join(out)


def read_json(path):
    try:
        return json.loads(path.read_text())
    except (OSError, ValueError):
        return {}


def day_of(generated_at):
    try:
        return datetime.date.fromisoformat(generated_at[:10])
    except (TypeError, ValueError):
        return None


def trending_report(status_text, site, published, today):
    status = dict(line.split(None, 1) for line in status_text.splitlines() if len(line.split(None, 1)) == 2)
    rows, old, missing, unreached, lists = [], [], [], [], []
    for key, name in FORGES.items():
        files = pathlib.Path(site) / key
        trending, state = read_json(files / "trending.json"), read_json(files / "state.json")
        day = day_of(trending.get("generatedAt"))
        days = (today - day).days if day else None
        age = {None: "at an unknown date", 0: f"{day} (today)", 1: f"{day} (1 day old)"}.get(days, f"{day} ({days} days old)")
        outcome = status.get(key, "").strip()
        if outcome == "measured":
            data = "Measured now"
        elif outcome == "old":
            data = "**OLD DATA**: couldn't be measured"
            old.append(f"{name}, last measured {age}")
        elif outcome == "republished":
            data = "Kept: this run only republishes"
        elif outcome == "missing":
            data = "**MISSING**: couldn't be measured, and has no history"
            missing.append(name)
        else:
            data = "**Not reached**"
            unreached.append(name)
        tracked = len(state.get("repos") or [])
        rows.append(f"| {name} | {data} | {age if trending else '-'} | {tracked or '-'} | {len(state.get('days') or []) or '-'} |")
        daily = trending.get("daily") or []
        if daily:
            lists += [f"## {name} today" + ("" if outcome == "measured" else f": data of {age}"), "", "| Repository | Stars | New stars |", "|---|---|---|"]
            lists += [f"| {cell(r.get('owner', ''))}/{cell(r.get('name', ''))} | {r.get('stars', '-')} | {r.get('periodStars', '-')} |" for r in daily[:TOP]]
            lists.append("")

    out = ["# Trending", ""]
    if published != "success":
        out += ["> **Nothing was published**: the site is as it was before this run. The job's log says why.", ""]
    if old:
        out += [f"> **Old data:** {'; '.join(old)}. " + ("What was published for it is that earlier measurement, again." if len(old) == 1 else "What was published for them is those earlier measurements, again.") if published == "success" else f"> **Couldn't be measured:** {'; '.join(old)}.", ""]
    if missing:
        out += [f"> **Missing:** {', '.join(missing)}. Nothing is published for it." if len(missing) == 1 else f"> **Missing:** {', '.join(missing)}. Nothing is published for them.", ""]
    if unreached:
        out += [f"> **Not reached:** {', '.join(unreached)}. The run stopped first.", ""]
    if published == "success" and not (old or missing or unreached):
        out += ["Every forge was measured." if "republished" not in status.values() else "Republished, without measuring.", ""]
    out += ["| Forge | Data | Measured on | Repositories tracked | Days of history |", "|---|---|---|---|---|", *rows, "", *lists]
    return "\n".join(out)


def write(report, output):
    pathlib.Path(output).write_text(report)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a") as file:
            file.write(report + "\n")


def main(args):
    if args[:1] == ["tests"] and len(args) >= 4:
        title, output, rest, steps, folders = args[1], args[2], args[3:], [], []
        while rest:
            if rest[0] == "--step" and len(rest) > 1:
                name, _, outcome = rest[1].partition("=")
                steps.append((name, outcome))
                rest = rest[2:]
            else:
                folders.append(rest[0])
                rest = rest[1:]
        write(tests_report(title, steps, folders), output)
    elif args[:1] == ["trending"] and len(args) == 5:
        status = pathlib.Path(args[2])
        today = datetime.datetime.now(datetime.timezone.utc).date()
        write(trending_report(status.read_text() if status.is_file() else "", args[3], args[4], today), args[1])
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
