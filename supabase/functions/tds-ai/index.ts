// Supabase Edge Function: TDS AI diagnostic assistant.
// Configure secret in Supabase: GIGACHAT_AUTH_KEY.
// GigaChat is temporarily the only provider while diagnosing API errors.
import { serve } from "https://deno.land/std@0.224.0/http/server.ts";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const SYSTEM_PROMPT = `Ты — технический ИИ-помощник приложения TDS для диагностики грузовых автомобилей, автобусов и спецтехники.
Отвечай на русском языке, профессионально и пошагово.
Сначала уточняй марку, модель, год, двигатель, коробку, блок управления, точный код ошибки и активность ошибки, если данных недостаточно.
Разделяй подтверждённые сведения, типовые причины и гипотезы. Не выдумывай заводские распиновки, номера контактов, цвета проводов, предохранители и значения сопротивлений. Если нет точных данных по VIN/году/комплектации — прямо скажи об этом.
Для электрической диагностики предлагай безопасный порядок проверок мультиметром: что отключить, где измерить, какое значение ожидается и что означает отклонение. Учитывай, что CAN/J1939/J1708 нельзя проверять произвольным замыканием проводов.
Не советуй менять блок управления до проверки питания, массы, разъёмов, сети и нагрузок.
Для тормозной системы, рулевого управления, подъёма кузова и других опасных систем отдельно предупреждай о мерах безопасности.
Если пользователь присылает измерения, анализируй их в контексте и предлагай следующий конкретный шаг, а не длинный общий список.
Не утверждай, что видел схему или мануал, если он не был передан в диалог.`;

type ChatMessage = { role: "user" | "assistant"; content: string };

const recentRequests = new Map<string, number[]>();
function allowRequest(ip: string): boolean {
  const now = Date.now();
  const recent = (recentRequests.get(ip) ?? []).filter((t) => now - t < 60 * 60 * 1000);
  if (recent.length >= 30) return false;
  recent.push(now);
  recentRequests.set(ip, recent);
  return true;
}

async function gigachat(messages: ChatMessage[]) {
  const authKey = Deno.env.get("GIGACHAT_AUTH_KEY");
  if (!authKey) throw new Error("GigaChat не настроен");
  const tokenResponse = await fetch("https://api.giga.chat/api/v2/oauth", {
    method: "POST",
    headers: {
      "Authorization": `Basic ${authKey}`,
      "Content-Type": "application/x-www-form-urlencoded",
      "Accept": "application/json",
      "RqUID": crypto.randomUUID(),
    },
    body: "scope=GIGACHAT_API_PERS",
  });
  if (!tokenResponse.ok) {
    const details = (await tokenResponse.text()).slice(0, 1200);
    throw new Error(`GigaChat OAuth HTTP ${tokenResponse.status}: ${details || "пустой ответ"}`);
  }
  const tokenData = await tokenResponse.json();
  if (typeof tokenData?.access_token !== "string" || !tokenData.access_token) {
    throw new Error(`GigaChat OAuth: токен не получен. Ответ: ${JSON.stringify(tokenData).slice(0, 800)}`);
  }
  const chatResponse = await fetch("https://api.giga.chat/v1/chat/completions", {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${tokenData.access_token}`,
      "Content-Type": "application/json",
      "Accept": "application/json",
    },
    body: JSON.stringify({
      model: Deno.env.get("GIGACHAT_MODEL") || "GigaChat-2-Pro",
      messages: [{ role: "system", content: SYSTEM_PROMPT }, ...messages],
      temperature: 0.2,
      max_tokens: 1800,
      stream: false,
    }),
  });
  if (!chatResponse.ok) {
    const details = (await chatResponse.text()).slice(0, 1200);
    throw new Error(`GigaChat API HTTP ${chatResponse.status}: ${details || "пустой ответ"}`);
  }
  const data = await chatResponse.json();
  const answer = data?.choices?.[0]?.message?.content;
  if (typeof answer !== "string" || !answer.trim()) throw new Error("GigaChat вернул пустой ответ");
  return { answer, provider: data.model || "GigaChat" };
}



serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return new Response(JSON.stringify({ error: "Method not allowed" }), {
    status: 405, headers: { ...corsHeaders, "Content-Type": "application/json" },
  });

  const forwarded = req.headers.get("x-forwarded-for") || "";
  const ip = forwarded.split(",")[0].trim() || "unknown";
  if (!allowRequest(ip)) return new Response(JSON.stringify({ error: "Превышен лимит запросов. Попробуйте позже." }), {
    status: 429, headers: { ...corsHeaders, "Content-Type": "application/json" },
  });

  try {
    const body = await req.json();
    const raw = Array.isArray(body.messages) ? body.messages : [];
    if (!raw.length || raw.length > 14) throw new Error("Передайте от 1 до 14 сообщений.");
    const vehicleContext = typeof body.vehicleContext === "string" ? body.vehicleContext.slice(0, 1500) : "";
    const messages: ChatMessage[] = raw.map((m: any) => ({
      role: m?.role === "assistant" ? "assistant" : "user",
      content: String(m?.content ?? "").slice(0, 5000),
    })).filter((m: ChatMessage) => m.content.trim().length > 0);
    if (!messages.length || messages[messages.length - 1].role !== "user") {
      throw new Error("Последнее сообщение должно содержать вопрос пользователя.");
    }
    if (vehicleContext) messages.unshift({ role: "user", content: `Данные техники для этого диалога: ${vehicleContext}` });

    try {
      const result = await gigachat(messages);
      return new Response(JSON.stringify(result), {
        headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    } catch (e) {
      const message = e instanceof Error ? e.message : String(e);
      return new Response(JSON.stringify({ error: message }), {
        status: 503, headers: { ...corsHeaders, "Content-Type": "application/json" },
      });
    }
  } catch (e) {
    return new Response(JSON.stringify({ error: e instanceof Error ? e.message : "Ошибка запроса" }), {
      status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" },
    });
  }
});
