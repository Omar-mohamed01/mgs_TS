#!/data/data/com.termux/files/usr/bin/bash
# Verify workspace hygiene (no copyrighted game files), local tools, and disk space.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
CI_MODE=0
if [ "${1:-}" = "--ci" ]; then
  CI_MODE=1
fi

echo "==> Checking repository for forbidden copyrighted/binary extensions..."
FORBIDDEN=$(find "$ROOT" -maxdepth 6 \
  -not -path "$ROOT/.git/*" \
  -not -path "$ROOT/dolphin-src/*" \
  -not -path "$ROOT/work/*" \
  \( -iname "*.iso" -o -iname "*.rvz" -o -iname "*.gcm" -o -iname "*.gcz" \
     -o -iname "*.wia" -o -iname "*.ciso" -o -iname "*.dol" -o -iname "*.rel" \
     -o -iname "*.dat" -o -iname "*.spd" -o -iname "*.spt" -o -iname "*.tpl" \
     -o -iname "*.bnr" \) 2>/dev/null || true)

if [ -n "$FORBIDDEN" ]; then
  echo "ERROR: Forbidden copyrighted/game-asset files detected inside project tree:" >&2
  echo "$FORBIDDEN" >&2
  exit 1
fi
echo "OK: No copyrighted disc images or extracted game assets found inside $ROOT."

if [ "$CI_MODE" = 1 ]; then
  exit 0
fi

echo "==> Checking available storage..."
df -h "$ROOT"

echo "==> Checking inspection tools..."
for cmd in git python3 zstd curl; do
  if command -v "$cmd" >/dev/null 2>&1; then
    echo "  $cmd: $(command -v "$cmd")"
  else
    echo "  $cmd: MISSING" >&2
  fi
done
