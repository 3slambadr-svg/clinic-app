'use strict';
// Helpers to build Firestore REST values (the shape the emulator's REST API expects).
// We use the emulator's REST API directly instead of the JS SDK: no npm dependencies,
// and the emulator reports the exact rule line that denied a write.

const str = (v) => ({ stringValue: v });
const num = (v) => ({ integerValue: String(v) });
const dbl = (v) => ({ doubleValue: v });
const bool = (v) => ({ booleanValue: v });
const map = (o) => ({ mapValue: { fields: o } });
const list = (a) => ({ arrayValue: { values: a } });
const nil = () => ({ nullValue: null });

module.exports = { str, num, dbl, bool, map, list, nil };
