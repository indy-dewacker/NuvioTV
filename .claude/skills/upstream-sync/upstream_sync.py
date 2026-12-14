#!/usr/bin/env python3
"""Deterministic helper for the /upstream-sync skill.

Every subcommand prints JSON on stdout. Git state is read from the repository
in --repo (default: the current directory); issue text and unit lists come in
through stdin or files, so nothing here touches the network.
"""
import argparse
import fnmatch
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

MARKER_RE = re.compile(r"<!--\s*upstream-sync:\s*last=(\S+?)\s*-->")
FILED_RE = re.compile(r"<!--\s*upstream-pr:\s*#(\d+)\s*-->")
FENCE_BLOCK_RE = re.compile(r"^(`{3,})[^\n]*\n.*?^\1[ \t]*$", re.S | re.M)
MERGE_PR_RE = re.compile(r"^Merge pull request #(\d+)\b")
SQUASH_PR_RE = re.compile(r"\(#(\d+)\)\s*$")

VERSION_FILES = {"version.properties", "version.txt", "version.json", "VERSION"}
HANDLED = {"filed", "dropped", "digested"}


def git(repo, *args, stdin=None, check=True):
    result = subprocess.run(
        ["git", *args], cwd=repo, input=stdin, capture_output=True, text=True,
        encoding="utf-8", errors="replace",
    )
    if check and result.returncode != 0:
        raise RuntimeError("git %s failed: %s" % (" ".join(args), result.stderr.strip()))
    return result


def lines(text):
    return [line for line in text.splitlines() if line]


# --- group -----------------------------------------------------------------

def commit_files(repo, sha):
    out = git(repo, "diff-tree", "--no-commit-id", "--name-only", "-r", "--root", sha).stdout
    return lines(out)


def group(repo, start, end):
    """PR units between start (exclusive) and end (inclusive), oldest first."""
    units = []
    for sha in lines(git(repo, "rev-list", "--first-parent", "--reverse", "%s..%s" % (start, end)).stdout):
        parents = git(repo, "rev-list", "--parents", "-n", "1", sha).stdout.split()[1:]
        subject = git(repo, "show", "-s", "--format=%s", sha).stdout.strip()
        body = git(repo, "show", "-s", "--format=%b", sha).stdout.strip()
        if len(parents) >= 2:
            match = MERGE_PR_RE.match(subject)
            if not match:
                continue  # a merge that is not a PR merge (a branch sync)
            commits = lines(git(repo, "rev-list", "--reverse", "--no-merges",
                                "%s..%s" % (parents[0], parents[1])).stdout)
            title = body.splitlines()[0] if body else subject
            base = parents[0]
            files = sorted({f for c in commits for f in commit_files(repo, c)})
            units.append({"pr": int(match.group(1)), "commits": commits or [sha], "files": files,
                          "title": title, "body": body, "base": base, "head": sha})
        else:
            match = SQUASH_PR_RE.search(subject)
            if not match:
                continue  # direct push without a PR number: nothing to key a ticket on
            units.append({"pr": int(match.group(1)), "commits": [sha], "files": sorted(commit_files(repo, sha)),
                          "title": subject, "body": body, "base": parents[0] if parents else None,
                          "head": sha})
    return units


# --- filter ----------------------------------------------------------------

def parse_exclusions(text):
    """Path patterns from list items: every backtick-quoted token."""
    patterns = []
    for line in text.splitlines():
        if line.lstrip().startswith("- "):
            patterns.extend(re.findall(r"`([^`]+)`", line))
    return patterns


def is_excluded(path, patterns):
    for pattern in patterns:
        if "*" in pattern:
            if fnmatch.fnmatchcase(path, pattern):
                return True
        elif path.startswith(pattern):
            return True
    return False


def is_noise(path):
    if path.startswith(".github/"):
        return True
    if re.search(r"(^|/)res/values-[^/]+/", path):
        return True
    return os.path.basename(path) in VERSION_FILES


def patch_ids(repo, *log_args):
    """Set of stable patch-ids for the commits selected by git log arguments."""
    log = git(repo, "log", "-p", "--no-merges", "--format=commit %H", *log_args).stdout
    if not log.strip():
        return set()
    out = git(repo, "patch-id", "--stable", stdin=log).stdout
    return {line.split()[0] for line in out.splitlines() if line.strip()}


def unit_patch_ids(repo, unit):
    ids = []
    for sha in unit["commits"]:
        out = git(repo, "patch-id", "--stable",
                  stdin=git(repo, "show", "--format=commit %H", sha).stdout).stdout
        if out.strip():
            ids.append(out.split()[0])
    return ids


def whole_diff_patch_id(repo, unit):
    first, last = unit["commits"][0], unit["commits"][-1]
    diff = git(repo, "diff", "--binary", "%s^" % first, last, check=False).stdout
    if not diff.strip():
        return None
    out = git(repo, "patch-id", "--stable", stdin=diff).stdout
    return out.split()[0] if out.strip() else None


def is_ancestor(repo, sha):
    return git(repo, "merge-base", "--is-ancestor", sha, "HEAD", check=False).returncode == 0


def in_history(repo, unit, head_ids):
    if not unit["commits"]:
        return False
    if unit["commits"] and all(is_ancestor(repo, c) for c in unit["commits"]):
        return True
    ids = unit_patch_ids(repo, unit)
    if ids and all(i in head_ids for i in ids):
        return True
    whole = whole_diff_patch_id(repo, unit)
    return whole is not None and whole in head_ids


def filter_units(repo, units, filed, exclusions_text, since=None):
    patterns = parse_exclusions(exclusions_text)
    head_files = set(lines(git(repo, "ls-tree", "-r", "--name-only", "HEAD").stdout))
    if since is None and units:
        base = git(repo, "merge-base", "HEAD", units[-1]["head"], check=False)
        since = base.stdout.strip() or None
    head_ids = patch_ids(repo, "%s..HEAD" % since) if since else set()
    kept, dropped = [], []
    for unit in units:
        files = unit["files"]
        reason = None
        if in_history(repo, unit, head_ids):
            reason = "in-history"
        elif unit["pr"] in filed:
            reason = "already-filed"
        elif files and all(is_noise(f) for f in files):
            reason = "noise"
        elif files and not any(f in head_files for f in files):
            reason = "files-gone"
        elif files and all(is_excluded(f, patterns) for f in files if f in head_files):
            reason = "excluded"
        if reason:
            dropped.append({"pr": unit["pr"], "reason": reason})
        else:
            kept.append(unit)
    return {"kept": kept, "dropped": dropped}


# --- markers ---------------------------------------------------------------

def marker_read(text):
    match = MARKER_RE.search(text)
    return match.group(1) if match else None


def marker_write(text, sha):
    marker = "<!-- upstream-sync: last=%s -->" % sha
    if MARKER_RE.search(text):
        return MARKER_RE.sub(lambda _m: marker, text, count=1)
    if text and not text.endswith("\n"):
        text += "\n"
    return text + marker + "\n"


def filed_prs(issues):
    """PR numbers carried by upstream-pr markers in issue bodies, fenced text ignored."""
    found = set()
    for issue in issues:
        body = FENCE_BLOCK_RE.sub("", issue.get("body") or "")
        found.update(int(n) for n in FILED_RE.findall(body))
    return sorted(found)


# --- select / watermark ----------------------------------------------------

def select(units, cap):
    """Oldest first within each kind, fixes before features; units arrive oldest first."""
    ordered = [u for u in units if u.get("kind") == "fix"] + [u for u in units if u.get("kind") != "fix"]
    return {"file": ordered[:cap], "overflow": ordered[cap:]}


def compute_watermark(units, current):
    """units: oldest first, each with head and status (filed, dropped, digested, anything else).

    The watermark is the head of the last unit before the first one that was
    not fully handled, so a capped or failed PR is never skipped.
    """
    mark = current
    for unit in units:
        if unit.get("status") not in HANDLED:
            break
        mark = unit["head"]
    return mark


# --- rendering -------------------------------------------------------------

def fence(text):
    """A code fence that no backtick run inside the text can close."""
    longest = max((len(run) for run in re.findall(r"`+", text)), default=0)
    ticks = "`" * max(3, longest + 1)
    return "%s\n%s\n%s" % (ticks, text, ticks)


def render_issue(item, hub=41):
    parts = [
        "Part of #%d" % hub,
        "",
        "<!-- upstream-pr: #%d -->" % item["pr"],
        "",
        "## Upstream title",
        fence(item.get("title", "")),
        "",
        "## Summary",
        item.get("summary", ""),
        "",
        "## Why it is relevant",
        item.get("why", ""),
        "",
        "## Files touched that still exist here",
        "\n".join("- `%s`" % f for f in item.get("files", [])) or "(none)",
        "",
        "## Apply status",
        item.get("apply", "unknown"),
        "",
        "## Upstream commit messages",
        fence("\n\n".join(item.get("messages", []))),
    ]
    return "\n".join(parts) + "\n"


def render_digest(borderline, overflow, filed):
    def entry(item):
        return "- #%d\n%s" % (item["pr"], fence(item.get("title", "")))
    parts = ["## upstream-sync run digest", "", "Filed: %s" % (", ".join("#%d" % n for n in filed) or "none")]
    parts += ["", "### Borderline (below the bar)"] + ([entry(i) for i in borderline] or ["none"])
    parts += ["", "### Overflow (beyond the cap, retried next run)"] + ([entry(i) for i in overflow] or ["none"])
    return "\n".join(parts) + "\n"


# --- apply-check -----------------------------------------------------------

def apply_check(repo, unit):
    """Dry-run the PR diff in a throwaway worktree; the worktree is always removed."""
    diff = git(repo, "diff", "--binary", unit["base"], unit["head"]).stdout
    tmp = tempfile.mkdtemp(prefix="upstream-sync-")
    tree = os.path.join(tmp, "tree")
    try:
        git(repo, "worktree", "add", "--detach", tree, "HEAD")
        result = subprocess.run(
            ["git", "apply", "--check", "-"], cwd=tree, input=diff, capture_output=True,
            text=True, encoding="utf-8", errors="replace",
        )
        if result.returncode == 0:
            return {"status": "clean"}
        files = []
        for line in result.stderr.splitlines():
            match = re.match(r"error: patch failed: (.+?):\d+$", line) or \
                re.match(r"error: (.+?): (patch does not apply|does not exist in index|already exists in working directory)", line)
            if match and match.group(1) not in files:
                files.append(match.group(1))
        return {"status": "conflicts", "files": files}
    finally:
        git(repo, "worktree", "remove", "--force", tree, check=False)
        git(repo, "worktree", "prune", check=False)
        shutil.rmtree(tmp, ignore_errors=True)


# --- cli -------------------------------------------------------------------

def read_json(path):
    if path == "-":
        return json.load(sys.stdin)
    with open(path, encoding="utf-8") as handle:
        return json.load(handle)


def read_text(path):
    if path == "-":
        return sys.stdin.read()
    with open(path, encoding="utf-8") as handle:
        return handle.read()


def out(value):
    json.dump(value, sys.stdout, indent=2)
    sys.stdout.write("\n")


def main(argv=None):
    parser = argparse.ArgumentParser(prog="upstream_sync")
    parser.add_argument("--repo", default=".")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p = sub.add_parser("preflight")
    p.add_argument("--remote", default="upstream")

    p = sub.add_parser("group")
    p.add_argument("--from", dest="start", required=True)
    p.add_argument("--to", dest="end", required=True)

    p = sub.add_parser("filter")
    p.add_argument("--units", default="-")
    p.add_argument("--filed", required=True, help="file with one PR number per line")
    p.add_argument("--exclusions", required=True)
    p.add_argument("--since", default=None)

    sub.add_parser("marker-read")
    p = sub.add_parser("marker-write")
    p.add_argument("--sha", required=True)
    sub.add_parser("filed-prs")

    p = sub.add_parser("select")
    p.add_argument("--cap", type=int, default=10)
    p.add_argument("--units", default="-")

    p = sub.add_parser("watermark")
    p.add_argument("--current", required=True)
    p.add_argument("--units", default="-")

    p = sub.add_parser("apply-check")
    p.add_argument("--pr", type=int, required=True)
    p.add_argument("--units", required=True)

    sub.add_parser("render-issue")
    sub.add_parser("render-digest")

    args = parser.parse_args(argv)
    repo = args.repo
    if args.cmd == "preflight":
        result = git(repo, "remote", "get-url", args.remote, check=False)
        if result.returncode != 0:
            sys.stderr.write("git remote '%s' is missing; add it before running /upstream-sync "
                             "(git remote add %s https://github.com/NuvioMedia/NuvioTV.git)\n"
                             % (args.remote, args.remote))
            return 2
        out({"remote": args.remote, "url": result.stdout.strip()})
    elif args.cmd == "group":
        out(group(repo, args.start, args.end))
    elif args.cmd == "filter":
        filed = {int(x) for x in lines(read_text(args.filed))}
        out(filter_units(repo, read_json(args.units), filed, read_text(args.exclusions), args.since))
    elif args.cmd == "marker-read":
        out(marker_read(sys.stdin.read()))
    elif args.cmd == "marker-write":
        sys.stdout.write(marker_write(sys.stdin.read(), args.sha))
    elif args.cmd == "filed-prs":
        out(filed_prs(json.load(sys.stdin)))
    elif args.cmd == "select":
        out(select(read_json(args.units), args.cap))
    elif args.cmd == "watermark":
        out(compute_watermark(read_json(args.units), args.current))
    elif args.cmd == "apply-check":
        unit = next((u for u in read_json(args.units) if u["pr"] == args.pr), None)
        if unit is None:
            sys.stderr.write("PR #%d is not in the units file\n" % args.pr)
            return 2
        out(apply_check(repo, unit))
    elif args.cmd == "render-issue":
        sys.stdout.write(render_issue(json.load(sys.stdin)))
    elif args.cmd == "render-digest":
        data = json.load(sys.stdin)
        sys.stdout.write(render_digest(data.get("borderline", []), data.get("overflow", []), data.get("filed", [])))
    return 0


if __name__ == "__main__":
    sys.exit(main())
