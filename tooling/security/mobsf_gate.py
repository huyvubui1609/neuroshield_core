#!/usr/bin/env python3
"""Fails when a MobSF static-scan report has a high-severity finding that the baseline does not list.

    python3 tooling/security/mobsf_gate.py mobsf-report.json docs/security/mobsf-baseline.json
    python3 tooling/security/mobsf_gate.py mobsf-report.json docs/security/mobsf-baseline.json --write-baseline

Each finding gets a stable identifier: the rule id for code findings, the rule name for manifest findings,
the title for certificate findings and the description for network findings. A finding that disappears
from the report is reported so the baseline can be tightened, but it does not fail the gate.

Without a baseline file the gate cannot compare anything: it prints the findings, writes them next to the
report as a candidate baseline to review and commit, and exits 0 with a warning.
"""
import json
import sys


def high_findings(report):
    found = set()
    for rule, finding in (report.get("code_analysis", {}).get("findings") or {}).items():
        if (finding.get("metadata") or {}).get("severity") == "high":
            found.add("code:" + rule)
    for finding in report.get("manifest_analysis", {}).get("manifest_findings") or []:
        if finding.get("severity") == "high":
            found.add("manifest:" + str(finding.get("rule")))
    for finding in report.get("certificate_analysis", {}).get("certificate_findings") or []:
        # Each entry is [severity, description, title].
        if len(finding) >= 3 and finding[0] == "high":
            found.add("cert:" + str(finding[2]))
    for finding in report.get("network_security", {}).get("network_findings") or []:
        if finding.get("severity") == "high":
            found.add("network:" + str(finding.get("description")))
    return sorted(found)


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    report_path, baseline_path = argv[1], argv[2]
    with open(report_path, encoding="utf-8") as f:
        current = high_findings(json.load(f))

    if "--write-baseline" in argv:
        with open(baseline_path, "w", encoding="utf-8") as f:
            json.dump({"high": current}, f, indent=2)
            f.write("\n")
        print(f"Wrote {len(current)} high-severity finding(s) to {baseline_path}")
        return 0

    try:
        with open(baseline_path, encoding="utf-8") as f:
            baseline = set(json.load(f)["high"])
    except FileNotFoundError:
        candidate = report_path + ".baseline-candidate.json"
        with open(candidate, "w", encoding="utf-8") as f:
            json.dump({"high": current}, f, indent=2)
            f.write("\n")
        print(f"::warning::No MobSF baseline at {baseline_path}, so nothing was compared. "
              f"Review {candidate} ({len(current)} high-severity finding(s)) and commit it as the baseline.")
        for finding in current:
            print("  " + finding)
        return 0

    new = [finding for finding in current if finding not in baseline]
    fixed = sorted(baseline - set(current))
    for finding in fixed:
        print(f"No longer reported, remove it from the baseline: {finding}")
    if new:
        print(f"::error::{len(new)} new high-severity MobSF finding(s):")
        for finding in new:
            print("  " + finding)
        return 1
    print(f"No new high-severity findings ({len(current)} known).")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
