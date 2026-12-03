import { useQuery } from "@tanstack/react-query";
import { Plus, X } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Button } from "@/components/ui/button";
import { Select } from "@/components/ui/select";
import type { FieldFilter, FieldOp } from "@/lib/api/types";
import { q } from "@/lib/queries";
import { FieldValueInput, fieldOpsFor, opTakesValue, useFieldOpLabel } from "./fieldRules";

const MAX_FIELD_FILTERS = 20;

export function ViewFieldFilters({ filters, onChange }: {
  filters: FieldFilter[];
  onChange: (filters: FieldFilter[]) => void;
}) {
  const { t } = useTranslation("settingsInbox");
  const { data } = useQuery(q.customFields());
  const fieldOpLabel = useFieldOpLabel();
  const fields = (data ?? []).filter((f) => f.entity === "ticket");
  const availableFields = fields.filter((field) => !field.archived);
  if (!availableFields.length && !filters.length) return null;

  const update = (index: number, patch: Partial<FieldFilter>) =>
    onChange(filters.map((filter, i) => i === index ? { ...filter, ...patch } : filter));

  const add = () => {
    const field = availableFields[0];
    if (!field || filters.length >= MAX_FIELD_FILTERS) return;
    onChange([...filters, { key: field.key, op: fieldOpsFor(field.type)[0], value: "" }]);
  };

  return (
    <section className="flex flex-col gap-2" aria-label={t("customFields.ticketGroup")}>
      <div className="flex items-center justify-between gap-2">
        <div className="label-caps">{t("customFields.ticketGroup")}</div>
        <Button variant="ghost" size="xs" icon={<Plus />} onClick={add} disabled={!availableFields.length || filters.length >= MAX_FIELD_FILTERS}>
          {t("views.addFieldFilter")}
        </Button>
      </div>
      {filters.map((filter, index) => {
        const current = fields.find((field) => field.key === filter.key);
        const options = availableFields.map((f) => ({ value: f.key, label: f.name }));
        if (current?.archived || !current) options.push({ value: filter.key, label: current?.name ?? filter.key });
        return (
          <div key={index} className="flex flex-col gap-2 rounded-lg border border-line px-3 py-2.5">
            <div className="flex flex-wrap items-center gap-2">
              <Select
                size="sm"
                value={filter.key}
                aria-label={t("edit.field")}
                options={options}
                className="min-w-[110px] flex-1"
                onChange={(key) => {
                  const field = fields.find((f) => f.key === key);
                  if (field) update(index, { key, op: fieldOpsFor(field.type)[0], value: "" });
                }}
              />
              {current && (
                <Select<FieldOp>
                  size="sm"
                  value={filter.op}
                  aria-label={t("edit.operator")}
                  options={fieldOpsFor(current.type).map((value) => ({ value, label: fieldOpLabel(value, current.type) }))}
                  className="min-w-[90px] flex-1"
                  onChange={(op) => update(index, { op, value: "" })}
                />
              )}
              <Button variant="ghost" size="xs" square
                aria-label={t("views.clear", { field: current?.name ?? filter.key })}
                icon={<X />} onClick={() => onChange(filters.filter((_, i) => i !== index))} />
            </div>
            {(!current || opTakesValue(filter.op)) && (
              <FieldValueInput field={current} op={filter.op} value={filter.value} includeMe
                onChange={(value) => update(index, { value })} />
            )}
          </div>
        );
      })}
    </section>
  );
}
