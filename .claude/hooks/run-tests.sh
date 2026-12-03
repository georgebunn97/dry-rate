#!/usr/bin/env bash
# Stop hook: when Claude finishes a turn that changed the plugin's code, run the full test suite
# (unit tests plus the end-to-end plugin tests). If any test fails, Claude is sent back to fix it.
#
# Skips the run when nothing under src/ or build.gradle has changed since the last passing run.

set -u
cd "$(dirname "$0")/../.." || exit 0

input="$(cat)"
retrying=false
if printf '%s' "$input" | grep -q '"stop_hook_active"[[:space:]]*:[[:space:]]*true'; then
	retrying=true
fi

# Fingerprint of every uncommitted change to the code and build
state="$( { git diff HEAD -- src build.gradle settings.gradle runelite-plugin.properties
	git ls-files --others --exclude-standard -- src | sort | while read -r f; do echo "$f"; cat "$f"; done; } 2>/dev/null | sha256sum | cut -d' ' -f1)"
empty="$(printf '' | sha256sum | cut -d' ' -f1)"
marker="build/.claude-last-tested"

if [ "$state" = "$empty" ] || { [ -f "$marker" ] && [ "$(cat "$marker")" = "$state" ]; }; then
	exit 0
fi

output="$(./gradlew test --console=plain -q 2>&1)"
status=$?

if [ $status -eq 0 ]; then
	mkdir -p build
	echo "$state" > "$marker"
	echo '{"systemMessage": "Dry Rate Tracker: all tests passed"}'
	exit 0
fi

failures="$(printf '%s\n' "$output" | grep -v -E 'WARNING|unchecked|Recompile' | tail -40)"
failed_tests="$(python3 - <<'EOF' 2>/dev/null
import glob, xml.etree.ElementTree as ET
for path in glob.glob('build/test-results/test/*.xml'):
    suite = ET.parse(path).getroot()
    for case in suite.findall('testcase'):
        problem = case.find('failure') if case.find('failure') is not None else case.find('error')
        if problem is not None:
            print('- %s.%s: %s' % (suite.get('name').split('.')[-1], case.get('name'), (problem.get('message') or '')[:300]))
EOF
)"
if [ "$retrying" = true ]; then
	# Already sent back once this turn; report rather than loop forever
	echo '{"systemMessage": "Dry Rate Tracker: tests are still failing. See ./gradlew test"}'
	exit 0
fi

{
	echo "Tests failed after your changes. Fix them before finishing (details: build/reports/tests/test/index.html)."
	if [ -n "$failed_tests" ]; then echo "$failed_tests"; else echo "$failures"; fi
} >&2
exit 2
