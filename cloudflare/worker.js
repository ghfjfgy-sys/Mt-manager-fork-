export default {
  async fetch(request, env) {
    const origin = request.headers.get("Origin") || "";
    const cors = {
      "Access-Control-Allow-Origin": origin || "*",
      "Access-Control-Allow-Methods": "POST, OPTIONS, GET",
      "Access-Control-Allow-Headers": "Content-Type",
      "Vary": "Origin"
    };
    const json = (data, status = 200) => new Response(JSON.stringify(data), {
      status, headers: { "Content-Type": "application/json; charset=utf-8", ...cors }
    });

    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "sciwrite-lab-ai", model: "@cf/meta/llama-3.1-8b-instruct" });
    }
    if (request.method !== "POST" || url.pathname !== "/api/chat") return json({ error: "Not found" }, 404);

    const length = Number(request.headers.get("Content-Length") || 0);
    if (length > 12000) return json({ error: "Request too large" }, 413);
    let body;
    try { body = await request.json(); } catch { return json({ error: "Invalid JSON" }, 400); }

    const message = typeof body.message === "string" ? body.message.trim() : "";
    const history = Array.isArray(body.history) ? body.history.slice(-8) : [];
    if (!message || message.length > 4000) return json({ error: "Message must be 1–4000 characters" }, 400);

    const messages = [
      { role: "system", content: "You are SciWrite Lab AI, a helpful general-purpose assistant. Reply in the user's language. Be accurate, clear, and safe. Do not claim to have performed actions you have not performed. For scientific writing, distinguish evidence from opinion and encourage source verification." },
      ...history.filter(x => x && ["user", "assistant"].includes(x.role) && typeof x.content === "string")
        .map(x => ({ role: x.role, content: x.content.slice(0, 4000) })),
      { role: "user", content: message }
    ];

    try {
      const result = await env.AI.run("@cf/meta/llama-3.1-8b-instruct", { messages, max_tokens: 700, temperature: 0.6 });
      const reply = result?.response || result?.result?.response;
      if (typeof reply !== "string" || !reply.trim()) return json({ error: "Model returned an empty response" }, 502);
      return json({ reply: reply.trim(), model: "@cf/meta/llama-3.1-8b-instruct" });
    } catch {
      return json({ error: "AI service temporarily unavailable" }, 502);
    }
  }
};
