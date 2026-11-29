import assert from "node:assert/strict";
import { test } from "node:test";
import { matchConfirmPhrase } from "./matchConfirmPhrase.ts";

test("confirm phrases", () => {
  for (const p of ["haan", "ha", "yes", "confirm", "ok", "kar do", "theek hai", "  Haan  ", "YES", "Haan.", "kar  do"])
    assert.equal(matchConfirmPhrase(p), "confirm", p);
});

test("cancel phrases", () => {
  for (const p of ["nahi", "no", "cancel", "ruko", "rehne do", " Nahi! ", "Rehne Do."])
    assert.equal(matchConfirmPhrase(p), "cancel", p);
});

test("anything longer is a normal command", () => {
  for (const p of ["nahi, 4 bag", "haan par 4 bag", "haan, UPI se de diya", "nahi, kal dega", "ok sunita ko 500 diya", "", "   ", "okay", "yes please"])
    assert.equal(matchConfirmPhrase(p), null, p);
});
