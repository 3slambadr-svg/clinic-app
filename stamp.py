#!/usr/bin/env python3
"""يختم صفحة المتابعة بوقت التوليد نفسه — آخر خطوة قبل أي commit ودفع.

بيظبط حاجتين مع بعض من نفس اللحظة:
  • <time id="pageUpdated" datetime="...">  (ده اللي الجافاسكريبت بيقراه)
  • النص الظاهر «22/12/2026 · 4:55 م · القاهرة» و«آخر تحديث» في الساعة
وبيتأكد إن العدّادات = عدد الصفوف.
"""
import re
import sys
from datetime import datetime, timezone, timedelta

PATH = "/workspace/push-repo/native-progress.html"
AR = "٠١٢٣٤٥٦٧٨٩"


def ar(s):
    return "".join(AR[int(c)] if c.isdigit() else c for c in str(s))


def main():
    now = datetime.now(timezone.utc).astimezone(timezone(timedelta(hours=2)))  # القاهرة
    s = open(PATH, encoding="utf-8").read()

    iso = now.strftime("%Y-%m-%dT%H:%M:%S+02:00")
    stamp_text = "%s · %s · القاهرة" % (
        ar(now.strftime("%d/%m/%Y")),
        ar(now.strftime("%-I:%M")).strip() + (" م" if now.hour >= 12 else " ص"))
    short = ar(now.strftime("%-I:%M")).strip() + (" م" if now.hour >= 12 else " ص")

    s, n1 = re.subn(r'(<time class="stamp" id="pageUpdated" datetime=")[^"]*(">)[^<]*(</time>)',
                    r"\g<1>" + iso + r"\g<2>" + stamp_text + r"\g<3>", s)
    s, n2 = re.subn(r'(<time class="clock-value" id="clockLast">)[^<]*(</time>)',
                    r"\g<1>" + short + r"\g<2>", s)
    s, n3 = re.subn(r'(<time class="clock-value" id="clockNow">)[^<]*(</time>)',
                    r"\g<1>" + ar(now.strftime("%-I:%M:%S")).strip() + (" م" if now.hour >= 12 else " ص") + r"\g<2>", s)
    open(PATH, "w", encoding="utf-8").write(s)

    # تحقق: العدّادات = عدد الصفوف، والوقت اللي في الملف = دلوقتي
    def count(sec):
        i = s.index('id="%s"' % sec)
        j = s.index("</section>", i)
        return s[i:j].count('<li class="item">')

    rows = {"appCount": count("appItemsSection"),
            "updatedCount": count("updatedItemsSection"),
            "workCount": count("workItemsSection")}
    ok = True
    for cid, n in rows.items():
        got = re.search(r'id="%s">([^<]*)' % cid, s).group(1)
        if got != ar(n):
            print("COUNT MISMATCH", cid, got, "rows", n)
            ok = False
    if iso not in s:
        print("STAMP MISSING", iso)
        ok = False
    print("STAMPED", iso, "| text:", stamp_text, "| counters:", {k: ar(v) for k, v in rows.items()})
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
