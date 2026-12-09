export function maskAccountNumber(accountNumber: string | null | undefined): string {
  if (!accountNumber?.trim()) return "";

  const digits = accountNumber.replace(/\D/g, "");
  return digits.length > 4 ? `•••-•••-${digits.slice(-4)}` : "•••-•••-••••";
}
