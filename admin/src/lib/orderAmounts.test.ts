import { describe, expect, it } from "vitest";
import { refundAmountMinor } from "./orderAmounts";

describe("refund amounts", () => {
  const usd = { provider: "stripe", currency: "usd" } as const;

  it("converts decimal entries exactly without rounding", () => {
    expect(refundAmountMinor("12.34", usd)).toBe(1234);
    expect(refundAmountMinor("0,29", usd)).toBe(29);
    expect(refundAmountMinor(".01", usd)).toBe(1);
    for (const value of ["", "0.00", "-5", "1.005", "1,000.00", "1e2", "90071992547409.92"]) {
      expect(refundAmountMinor(value, usd), value).toBeNull();
    }
  });

  it("preserves Stripe's whole amounts for JPY and two-place encoding for ISK and UGX", () => {
    expect(refundAmountMinor("500", { provider: "stripe", currency: "jpy" })).toBe(500);
    for (const currency of ["ISK", "UGX"]) {
      expect(refundAmountMinor("5", { provider: "stripe", currency })).toBe(500);
      expect(refundAmountMinor("5.01", { provider: "stripe", currency })).toBeNull();
    }
  });
});
