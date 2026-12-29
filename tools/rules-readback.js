// قراية القواعد المنشورة ومقارنتها بالبصمة المثبتة.
// الخطوة اللي قبله: افتح https://console.firebase.google.com/u/0/project/clinic-app-8a117/firestore/rules
// (المحرر لازم يكون محمّل) وبعدين شغّل السكربت ده في نفس الصفحة.
(async () => {
  const PINNED_SHA = "56e70887e51d4c1633fd3da69d5720b8aa7a2a93b4e94493681dbc6be63c6b62";
  const PINNED_BYTES = 15007;
  const PINNED_AT = "f0f5389 (منشور 29/12 17:11)";
  const el = document.querySelector(".cm-content");
  const view = el && el.cmView && el.cmView.view;
  if (!view) return JSON.stringify({ok: false, error: "محرر القواعد مش محمّل في الصفحة"});
  const text = view.state.doc.toString();
  const bytes = new TextEncoder().encode(text);
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  const sha = [...new Uint8Array(digest)].map(b => b.toString(16).padStart(2, "0")).join("");
  const ok = sha === PINNED_SHA && bytes.length === PINNED_BYTES;
  const out = {ok, bytes: bytes.length, sha256: sha, pinned: PINNED_SHA, pinnedBytes: PINNED_BYTES, pinnedAt: PINNED_AT};
  if (!ok) {
    out.alarm = "القواعد المنشورة اتغيرت عن المثبت: حد عدّل من الكونسول أو اتنشر نص تاني";
    out.hasAudit = text.includes("match /audit");
    out.hasItemsMatchPrice = text.includes("itemsMatchPrice");
    out.lines = text.split("\n").length;
  }
  return JSON.stringify(out);
})()
