// Copyright (c) 2027 Brenno Giovanini de Moura
// SPDX-License-Identifier: MIT
//
// How JavaScript writes numbers, as the reference for every Kotlin target. Run from the root of the repository:
//   osascript -l JavaScript scripts/generate-numbers.js > core/src/test/resources/numbers.tsv
// One number a line: its bits in hexadecimal, String(value), and its magnitude with at most three decimals.

let seed = 0x2545f491;
function next() {
  seed ^= seed << 13;
  seed ^= seed >>> 17;
  seed ^= seed << 5;
  return seed >>> 0;
}

const view = new DataView(new ArrayBuffer(8));
const shown = new Intl.NumberFormat("en", { maximumFractionDigits: 3, useGrouping: false });
const lines = ["# bits\tString(value)\tthree decimals"];

function add(value) {
  if (!Number.isFinite(value)) return;
  view.setFloat64(0, value);
  const hex = [0, 4].map((at) => view.getUint32(at).toString(16).padStart(8, "0")).join("");
  lines.push([hex, String(value), shown.format(Math.abs(value))].join("\t"));
}

[0, 1, -1, 0.5, 1.5, 0.1 + 0.2, 1.0005, 2.0005, 1.9995, 0.0005, 0.00049, 100.125, 1e-6, 1e-7, 1.5e-7,
  123e-20, 1e20, 1e21, 1.5e21, 1e22, 1e23, 9e23, 5e-324, 2.2250738585072014e-308, 1.7976931348623157e308,
  9007199254740991, 9007199254740992, 9007199254740994, 1234567890123456789, 100, 1000000, 12345.678].forEach(add);

for (let index = 0; index < 1500; index++) {
  view.setUint32(0, next());
  view.setUint32(4, next());
  add(view.getFloat64(0));
}
for (let index = 0; index < 1500; index++) {
  add((next() % 2000000000) / Math.pow(10, next() % 10) * (next() % 5 === 0 ? -1 : 1));
}
for (let index = 0; index < 500; index++) {
  add((next() % 100000 * 10 + 5) / 10000);
}

lines.join("\n");
