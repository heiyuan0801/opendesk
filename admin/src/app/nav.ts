import { Activity, Building2, CreditCard, FileText, FlaskConical, Globe, KeyRound, Languages, LayoutDashboard, ListChecks, Mail, Megaphone, Receipt, ScrollText, ShieldCheck, Sparkles, Users, type LucideIcon } from "lucide-react";
import type { AdminPermission } from "@/lib/api/types";

export type NavId = "overview" | "workspaces" | "testWorkspaces" | "users" | "jobs" | "health" | "audit" | "admins" | "campaigns" | "orders" | "siteSettings" | "sitePolicies" | "platformMail" | "platformSocialLogin" | "platformBilling" | "platformAI" | "platformTranslation";

export type NavItem = {
  to: "/" | "/workspaces" | "/test-workspaces" | "/users" | "/jobs" | "/health" | "/audit" | "/admins" | "/campaigns" | "/orders" | "/site-settings" | "/site-policies" | "/platform-mail" | "/platform-social-login" | "/platform-billing" | "/platform-ai" | "/platform-translation";
  /** Its label is `nav.<id>` in the shell catalog, its shortcut's `shortcuts.go.<id>`. */
  id: NavId;
  icon: LucideIcon;
  keys: string;
  platformSettings?: true;
  /** Shown only to admins who hold it. */
  perm?: AdminPermission;
};

export const NAV: NavItem[] = [
  { to: "/", id: "overview", icon: LayoutDashboard, keys: "g o" },
  { to: "/workspaces", id: "workspaces", icon: Building2, keys: "g w" },
  { to: "/test-workspaces", id: "testWorkspaces", icon: FlaskConical, keys: "g t", perm: "workspaces.test" },
  { to: "/users", id: "users", icon: Users, keys: "g u" },
  { to: "/jobs", id: "jobs", icon: ListChecks, keys: "g j" },
  { to: "/health", id: "health", icon: Activity, keys: "g h" },
  { to: "/audit", id: "audit", icon: ScrollText, keys: "g l" },
  { to: "/admins", id: "admins", icon: ShieldCheck, keys: "g a" },
  { to: "/campaigns", id: "campaigns", icon: Megaphone, keys: "g c" },
  { to: "/orders", id: "orders", icon: Receipt, keys: "g r" },
  { to: "/site-settings", id: "siteSettings", icon: Globe, keys: "g s", perm: "admins.manage", platformSettings: true },
  { to: "/site-policies", id: "sitePolicies", icon: FileText, keys: "g p", perm: "admins.manage", platformSettings: true },
  { to: "/platform-mail", id: "platformMail", icon: Mail, keys: "g m", perm: "admins.manage", platformSettings: true },
  { to: "/platform-social-login", id: "platformSocialLogin", icon: KeyRound, keys: "g i", perm: "admins.manage", platformSettings: true },
  { to: "/platform-billing", id: "platformBilling", icon: CreditCard, keys: "g b", perm: "admins.manage", platformSettings: true },
  { to: "/platform-ai", id: "platformAI", icon: Sparkles, keys: "g n", perm: "admins.manage", platformSettings: true },
  { to: "/platform-translation", id: "platformTranslation", icon: Languages, keys: "g f", perm: "admins.manage", platformSettings: true },
];

/** The shortcuts dialog: each label is a key of the shell catalog. */
export const SHORTCUTS = [
  { keys: "/", label: "shortcuts.search", perm: undefined },
  ...NAV.map((n) => ({ keys: n.keys, label: `shortcuts.go.${n.id}` as const, perm: n.perm })),
  { keys: "?", label: "shortcuts.dialog", perm: undefined },
] as const;
