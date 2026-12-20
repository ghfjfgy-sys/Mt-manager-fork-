const MODEL = '@cf/zai-org/glm-4.7-flash';
const WINDOW_MS = 60_000;
const LIMIT = 12;
const clients = new Map();

function extractText(result) {
  if (typeof result === 'string') return result;
  const message = result?.choices?.[0]?.message ?? result?.result?.choices?.[0]?.message;
  const content = message?.content;
  if (typeof content === 'string') return content;
  if (Array.isArray(content)) return content.map(part => typeof part === 'string' ? part : part?.text || '').join('');
  return result?.response ?? result?.result?.response ?? result?.output_text ?? result?.text ?? '';
}

export default {
  async fetch(request, env) {
    const cors = {
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type',
      'Access-Control-Max-Age': '86400',
      'Vary': 'Origin'
    };
    const json = (data, status = 200, extra = {}) => new Response(JSON.stringify(data), {
      status,
      headers: { 'Content-Type': 'application/json; charset=utf-8', ...cors, ...extra }
    });
    if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers: cors });
    const url = new URL(request.url);
    if (request.method === 'GET' && (url.pathname === '/' || url.pathname === '/health')) {
      return json({ ok: true, service: 'sciwrite-lab-ai', status: 'online', public_api: true, authentication_required: false, model: MODEL, endpoint: 'POST /api/chat' });
    }
    if (request.method !== 'POST' || url.pathname !== '/api/chat') return json({ error: 'Not found' }, 404);
    if (!env.AI || typeof env.AI.run !== 'function') return json({ error: 'Workers AI binding AI is unavailable' }, 503);
    const ip = request.headers.get('CF-Connecting-IP') || 'unknown';
    const now = Date.now(), previous = clients.get(ip);
    const state = !previous || now - previous.start >= WINDOW_MS ? { start: now, count: 0 } : previous;
    state.count++; clients.set(ip, state);
    if (state.count > LIMIT) return json({ error: 'Rate limit exceeded. Try again in one minute.' }, 429, { 'Retry-After': String(Math.max(1, Math.ceil((WINDOW_MS - (now - state.start)) / 1000))) });
    if (clients.size > 5000) for (const [key, value] of clients) { if (now - value.start >= WINDOW_MS) clients.delete(key); if (clients.size <= 4000) break; }
    if (Number(request.headers.get('Content-Length') || 0) > 16000) return json({ error: 'Request is too large' }, 413);
    let raw;
    try { raw = await request.text(); if (new TextEncoder().encode(raw).byteLength > 16000) return json({ error: 'Request is too large' }, 413); }
    catch { return json({ error: 'Could not read request body' }, 400); }
    let body;
    try { body = JSON.parse(raw); } catch { return json({ error: 'Invalid JSON' }, 400); }
    const message = typeof body.message === 'string' ? body.message.trim() : '';
    if (!message || message.length > 2000) return json({ error: 'Message must be 1-2000 characters' }, 400);
    const history = Array.isArray(body.history) ? body.history.slice(-6) : [];
    const messages = [
      { role: 'system', content: 'You are SciWrite Lab AI, a helpful Arabic and multilingual assistant. Reply in the user language. Be accurate, clear, and safe. For scientific writing, distinguish evidence from opinion and encourage source verification.' },
      ...history.filter(x => x && ['user', 'assistant'].includes(x.role) && typeof x.content === 'string').map(x => ({ role: x.role, content: x.content.slice(0, 1000) })),
      { role: 'user', content: message }
    ];
    const requestId = crypto.randomUUID();
    try {
      const result = await env.AI.run(MODEL, { messages, max_tokens: 500, temperature: 0.5 });
      const reply = extractText(result);
      if (typeof reply !== 'string' || !reply.trim()) {
        console.error('Workers AI returned no readable text', { requestId, resultKeys: result && typeof result === 'object' ? Object.keys(result).slice(0, 20) : [] });
        return json({ error: 'Model returned no readable text', requestId, model: MODEL }, 502);
      }
      return json({ reply: reply.trim(), model: MODEL, requestId });
    } catch (error) {
      console.error('Workers AI invocation failed', { requestId, name: error?.name, message: String(error?.message || error).slice(0, 300) });
      return json({ error: 'AI service temporarily unavailable', requestId, model: MODEL, diagnostic: String(error?.message || error).slice(0, 250) }, 502);
    }
  }
};