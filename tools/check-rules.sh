#!/bin/sh
# المقارنة اللي لازم تحصل بعد كل نشر قواعد: النص المنشور (اللي اتقرا من محرر
# Firebase) مقابل firestore.rules اللي في الريبو، بايت ببايت.
#
# الاستخدام: tools/check-rules.sh /tmp/live.rules
set -eu
live="${1:?usage: check-rules.sh /tmp/live.rules}"
here=$(dirname "$0")
repo="$here/../firestore.rules"
[ -f "$live" ] || { echo "MISSING: $live"; exit 2; }
[ -f "$repo" ] || { echo "MISSING: $repo"; exit 2; }
if cmp -s "$live" "$repo"; then
  echo "OK $(wc -c < "$repo" | tr -d ' ') bytes sha256=$(sha256sum "$repo" | cut -d' ' -f1)"
else
  echo "MISMATCH: المنشور مش نفس الريبو"
  echo "live: $(wc -c < "$live" | tr -d ' ') bytes sha256=$(sha256sum "$live" | cut -d' ' -f1)"
  echo "repo: $(wc -c < "$repo" | tr -d ' ') bytes sha256=$(sha256sum "$repo" | cut -d' ' -f1)"
  exit 1
fi
