// Yaver'in Haiku bağlantısı (Supabase Edge Function).
// Telefondaki uygulama buraya gelir; Anthropic anahtarı yalnız burada durur.
// Secret'lar: ANTHROPIC_API_KEY, YAVER_KEY (uygulamada Ayarlar > Bağlantı'ya yazılan parola).
// İsteğe bağlı: YAVER_MODEL (varsayılan claude-haiku-5-5).
// "Verify JWT" kapalı yayınlanır; yetkiyi x-yaver-key başlığı denetler.

const json = (body: unknown, status: number) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "yalnız POST" }, 405);
  const key = Deno.env.get("YAVER_KEY");
  if (!key || req.headers.get("x-yaver-key") !== key) return json({ error: "yetkisiz" }, 401);
  const apiKey = Deno.env.get("ANTHROPIC_API_KEY");
  if (!apiKey) return json({ error: "ANTHROPIC_API_KEY tanımlı değil" }, 500);

  let b: Record<string, unknown>;
  try { b = await req.json(); } catch { return json({ error: "geçersiz gövde" }, 400); }

  // Uygulama sistem metnini, konuşmayı ve (ileride) araçları yollar; model ve üst sınır burada sabittir.
  const body: Record<string, unknown> = {
    model: Deno.env.get("YAVER_MODEL") ?? "claude-haiku-5-5",
    max_tokens: Math.min(Number(b.max_tokens) || 400, 1024),
    system: b.system,
    messages: b.messages,
  };
  if (b.tools) body.tools = b.tools;

  const r = await fetch("https://api.anthropic.com/v1/messages", {
    method: "POST",
    headers: { "x-api-key": apiKey, "anthropic-version": "2023-06-01", "content-type": "application/json" },
    body: JSON.stringify(body),
  });
  return new Response(await r.text(), { status: r.status, headers: { "content-type": "application/json" } });
});
