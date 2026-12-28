export function splitContactUserids(value?: string | null): string[] {
  if (!value) return [];
  return [...new Set(value.split(/[,，]/).map((item) => item.trim()).filter(Boolean))];
}

export function mergeContactUserids(...groups: Array<Array<string | null | undefined>>): string[] {
  const merged: string[] = [];
  const seen = new Set<string>();
  groups.flat().forEach((item) => {
    const userid = item?.trim();
    if (!userid || seen.has(userid)) return;
    seen.add(userid);
    merged.push(userid);
  });
  return merged;
}
