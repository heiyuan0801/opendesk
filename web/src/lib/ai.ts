// AI and translation availability and costs from GET /v1/ai/config.

import { useQuery } from "@tanstack/react-query";
import type { AIConfig, AIFeature, AISettings } from "./api/types";
import { q } from "./queries";

export type UseAI = {
  /** The instance has a provider and the workspace has AI switched on. */
  enabled: boolean;
  /** The workspace's selected translation channel is available and AI is switched on. */
  translationEnabled: boolean;
  config: AIConfig | null;
  features: AISettings | null;
  /** What a typical call of `feature` costs in US dollars, or null when unknown. */
  cost: (feature: AIFeature) => number | null;
};

export function useAI(): UseAI {
  const { data } = useQuery(q.aiConfig());
  const config = data ?? null;
  const enabled = !!config?.enabled && config.features?.enabled !== false;
  return {
    enabled,
    translationEnabled: config?.translation?.enabled ?? enabled,
    config,
    features: config?.features ?? null,
    cost: (f) => f === "translate" && config?.translation?.provider === "bilibili" ? null : config?.costs?.[f] ?? null,
  };
}
