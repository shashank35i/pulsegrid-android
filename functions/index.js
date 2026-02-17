const functions = require('firebase-functions');
const admin = require('firebase-admin');

try {
  admin.initializeApp();
} catch (err) {
  // already initialized in emulator/deployed env
}

const RATE_WINDOW_MS = 60 * 1000;
const RATE_MAX_PER_WINDOW = 5;
const rateBucket = new Map(); // patientId -> { count, windowStart }

function isRateLimited(patientId) {
  if (!patientId) return false;
  const now = Date.now();
  const bucket = rateBucket.get(patientId) || { count: 0, windowStart: now };
  if (now - bucket.windowStart > RATE_WINDOW_MS) {
    bucket.count = 0;
    bucket.windowStart = now;
  }
  bucket.count += 1;
  rateBucket.set(patientId, bucket);
  return bucket.count > RATE_MAX_PER_WINDOW;
}

exports.patientAiChat = functions.https.onRequest(async (req, res) => {
  if (req.method !== 'POST') {
    return res.status(405).json({ error: 'Method not allowed' });
  }

  const apiKey = process.env.OPENAI_API_KEY;
  if (!apiKey) {
    return res.status(500).json({ error: 'AI unavailable' });
  }

  const body = req.body || {};
  const patientId = (body.patientId || '').toString();
  if (!patientId) {
    return res.status(400).json({ error: 'patientId required' });
  }
  if (isRateLimited(patientId)) {
    return res.status(429).json({ error: 'Rate limit exceeded' });
  }

  const doctorId = (body.doctorId || '').toString();
  const category = (body.category || '').toString();
  const riskLevel = (body.riskLevel || 'LOW').toString();
  const userMessage = (body.userMessage || '').toString();
  const predictedItems = Array.isArray(body.predictedItems) ? body.predictedItems : [];
  const lastLabs = typeof body.lastLabs === 'object' && body.lastLabs !== null ? body.lastLabs : {};
  const conversationId = body.conversationId ? body.conversationId.toString() : undefined;

  const safeUserMessage = userMessage.slice(0, 500);
  const safeCategory = category.slice(0, 120);
  const safePredictedItems = predictedItems.slice(0, 6).map((item) => ({
    name: typeof item.name === 'string' ? item.name.slice(0, 80) : '',
    predictedValue: item.predictedValue,
    thresholdRule: typeof item.thresholdRule === 'string' ? item.thresholdRule.slice(0, 60) : '',
    confidence: item.confidence,
  }));

  const systemPrompt = [
    'Explain the patient risk and precautions in short bullet points.',
    'No diagnosis. Keep it concise and reassuring.',
    'Mention confidence if available. Suggest when to contact a doctor.',
  ].join(' ');

  const contextSummary = {
    patientId,
    doctorId,
    category: safeCategory,
    riskLevel,
    predictedItems: safePredictedItems,
    lastLabs,
  };

  const model = 'gpt-4o-mini';

  const input = [
    { role: 'system', content: systemPrompt },
    {
      role: 'user',
      content: JSON.stringify({
        context: contextSummary,
        question: safeUserMessage,
      }),
    },
  ];

  try {
    const response = await fetch('https://api.openai.com/v1/responses', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${apiKey}`,
      },
      body: JSON.stringify({
        model,
        input,
        max_output_tokens: 300,
      }),
    });

    if (!response.ok) {
      const errText = await response.text();
      return res.status(502).json({ error: 'AI service error', detail: errText });
    }

    const data = await response.json();
    const replyText =
      (data?.output_text || data?.output || data?.choices?.[0]?.message?.content || '').toString();

    return res.json({
      replyText,
      modelVersion: model,
      conversationId: conversationId || `conv_${patientId}_${Date.now()}`,
      usage: data?.usage || null,
      safetyTag: data?.safety || null,
    });
  } catch (err) {
    console.error('patientAiChat error', err);
    return res.status(500).json({ error: 'AI request failed' });
  }
});
