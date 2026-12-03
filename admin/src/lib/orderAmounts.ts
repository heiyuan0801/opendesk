import { intlLocale } from "@/i18n";
import type { AdminOrder } from "@/lib/api/types";

// Stripe's charge amounts apply its own minor units: https://docs.stripe.com/currencies
const STRIPE_WHOLE = new Set(["BIF", "CLP", "DJF", "GNF", "JPY", "KMF", "KRW", "MGA", "PYG", "RWF", "VND", "VUV", "XAF", "XOF", "XPF"]);
const STRIPE_PADDED_WHOLE = new Set(["ISK", "UGX"]);

type Currency = Pick<AdminOrder, "currency" | "provider">;

function currencyDigits({ currency, provider }: Currency) {
  const code = currency.toUpperCase();
  if (provider === "stripe") {
    if (STRIPE_WHOLE.has(code)) return { code, digits: 0, display: 0 };
    if (STRIPE_PADDED_WHOLE.has(code)) return { code, digits: 2, display: 0 };
  }
  return { code, digits: 2, display: 2 };
}

export function orderAmount(amount: number, currency: Currency): string {
  const { code, digits, display } = currencyDigits(currency);
  return new Intl.NumberFormat(intlLocale(), {
    style: "currency",
    currency: code,
    currencyDisplay: "code",
    minimumFractionDigits: display,
    maximumFractionDigits: display,
  }).format(amount / 10 ** digits);
}

/** Refund input is a decimal amount in the order currency, without separators for thousands. */
export function refundAmountMinor(text: string, currency: Currency): number | null {
  const amount = text.trim().match(/^(?:(\d+)(?:[.,](\d+))?|[.,](\d+))$/);
  if (!amount) return null;
  const { digits, display } = currencyDigits(currency);
  const fraction = amount[2] ?? amount[3] ?? "";
  if (fraction.length > display) return null;
  const minor = Number(`${amount[1] ?? "0"}${fraction.padEnd(digits, "0")}`);
  return Number.isSafeInteger(minor) && minor > 0 ? minor : null;
}
