// Supabase Edge Function: TDS AI diagnostic assistant.
// Configure secrets in Supabase: GIGACHAT_AUTH_KEY, YANDEX_API_KEY, YANDEX_FOLDER_ID.
// Optional: OPENAI_API_KEY. Provider order can be changed with AI_PROVIDER_ORDER.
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
  if (!tokenResponse.ok) throw new Error(`GigaChat OAuth: HTTP ${tokenResponse.status}`);
  const tokenData = await tokenResponse.json();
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
  if (!chatResponse.ok) throw new Error(`GigaChat: HTTP ${chatResponse.status}`);
  const data = await chatResponse.json();
  const answer = data?.choices?.[0]?.message?.content;
  if (typeof answer !== "string" || !answer.trim()) throw new Error("GigaChat вернул пустой ответ");
  return { answer, provider: data.model || "GigaChat" };
}

async function yandex(messages: ChatMessage[]) {
  const apiKey = Deno.env.get("YANDEX_API_KEY");
  const folderId = Deno.env.get("YANDEX_FOLDER_ID");
  if (!apiKey || !folderId) throw new Error("YandexGPT не настроен");
  const model = Deno.env.get("YANDEX_MODEL") || "yandexgpt-5.1";
  const response = await fetch("https://ai.api.cloud.yandex.net/v1/chat/completions", {
    method: "POST",
    headers: {
      "Authorization": `Api-Key ${apiKey}`,
      "OpenAI-Project": folderId,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      model: `gpt://${folderId}/${model}`,
      messages: [{ role: "system", content: SYSTEM_PROMPT }, ...messages],
      temperature: 0.2,
      max_tokens: 1800,
      stream: false,
    }),
  });
  if (!response.ok) throw new Error(`YandexGPT: HTTP ${response.status}`);
  const data = await response.json();
  const answer = data?.choices?.[0]?.message?.content;
  if (typeof answer !== "string" || !answer.trim()) throw new Error("YandexGPT вернул пустой ответ");
  return { answer, provider: data.model || model };
}

async function openai(messages: ChatMessage[]) {
  const apiKey = Deno.env.get("OPENAI_API_KEY");
  if (!apiKey) throw new Error("OpenAI API не настроен");
  const response = await fetch("https://api.openai.com/v1/chat/completions", {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${apiKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      model: Deno.env.get("OPENAI_MODEL") || "gpt-4.1-mini",
      messages: [{ role: "system", content: SYSTEM_PROMPT }, ...messages],
      temperature: 0.2,
      max_tokens: 1800,
    }),
  });
  if (!response.ok) throw new Error(`OpenAI API: HTTP ${response.status}`);
  const data = await response.json();
  const answer = data?.choices?.[0]?.message?.content;
  if (typeof answer !== "string" || !answer.trim()) throw new Error("OpenAI вернул пустой ответ");
  return { answer, provider: data.model || "OpenAI" };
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

    const configured = (Deno.env.get("AI_PROVIDER_ORDER") || "gigachat,yandex,openai")
      .split(",").map((x) => x.trim().toLowerCase()).filter(Boolean);
    const failures: string[] = [];
    for (const provider of configured) {
      try {
        let result;
        if (provider === "gigachat") result = await gigachat(messages);
        else if (provider === "yandex") result = await yandex(messages);
        else if (provider === "openai") result = await openai(messages);
        else continue;
        return new Response(JSON.stringify(result), {
          headers: { ...corsHeaders, "Content-Type": "application/json" },
        });
      } catch (e) {
        failures.push(e instanceof Error ? e.message : String(e));
      }
    }
    return new Response(JSON.stringify({
      error: failures.length ? failures.join("; ") : "Не настроен ни один провайдер ИИ.",
    }), { status: 503, headers: { ...corsHeaders, "Content-Type": "application/json" } });
  } catch (e) {
    return new Response(JSON.stringify({ error: e instanceof Error ? e.message : "Ошибка запроса" }), {
      status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" },
    });
  }
});
