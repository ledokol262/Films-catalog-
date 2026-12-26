#!/bin/bash
cd "$(dirname "$0")"
V=$(cat VERSION 2>/dev/null | tr -dc '0-9')
set +e
gradle assembleRelease --no-daemon 2>&1 | tee build.log
code=${PIPESTATUS[0]}
set -e
if [ "$code" -ne 0 ]; then
  {
    echo "## Ошибка сборки (версия ${V:-0})"
    echo "Скопируйте блок ниже и отправьте в чат:"
    echo '```'
    grep -E "^e: |^w: .*error|error:|What went wrong|Execution failed|AAPT|Missing class|Unresolved" -A2 build.log | head -60
    echo '```'
  } >> "${GITHUB_STEP_SUMMARY:-/dev/null}"
  exit "$code"
fi
mkdir -p dist
cp app/build/outputs/apk/release/app-release.apk "dist/FilmCatalog-v${V:-0}.apk"
