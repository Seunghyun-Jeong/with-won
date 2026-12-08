import { getLegalDetail, LawOpenApiError, searchLegal } from "./law-open-api";

async function canLookup(request: Request) {
  if (process.env.NODE_ENV === "development") return true;
  const authorization = request.headers.get("authorization");
  if (!authorization?.startsWith("Bearer ")) return false;
  const origin = process.env.EMPLOYEE_API_ORIGIN || "https://withwon.site";
  const response = await fetch(new URL("/api/v1/auth/session", origin), {
    headers: { authorization }, redirect: "error", cache: "no-store", signal: AbortSignal.timeout(5000),
  });
  if (response.status === 401 || response.status === 403) return false;
  if (!response.ok) throw new Error("Employee session unavailable");
  return (await response.json()).role === "EMPLOYEE";
}

export async function GET(request: Request) {
  const { searchParams } = new URL(request.url);
  const kind = searchParams.get("kind");
  const id = searchParams.get("id");
  const effectiveDate = searchParams.get("effectiveDate") ?? "";
  const query = searchParams.get("q")?.trim() ?? "";
  const page = Number(searchParams.get("page") ?? 1);

  if (kind !== "law" && kind !== "case") return Response.json({ error: "invalid" }, { status: 400 });
  const valid = id !== null
    ? /^\d{1,12}$/.test(id) && (kind === "case" || /^\d{8}$/.test(effectiveDate))
    : query.length > 0 && query.length <= 120 && Number.isSafeInteger(page) && page >= 1;
  if (!valid) return Response.json({ error: "invalid" }, { status: 400 });

  try {
    if (!await canLookup(request)) return Response.json({ error: "login" }, { status: 401 });
    const oc = process.env.LAW_OPEN_API_OC?.trim();
    if (!oc) return Response.json({ error: "unconfigured" }, { status: 503 });

    const result = id
      ? await getLegalDetail(kind, oc, id, effectiveDate)
      : await searchLegal(kind, oc, query, page);
    return Response.json(result, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    const code = error instanceof LawOpenApiError ? error.reason : "unavailable";
    return Response.json({ error: code }, { status: 502 });
  }
}
