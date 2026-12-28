import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT || 8080);
const UPSTREAM_DECISIONS_URL =
  process.env.GEMINI_DECISIONS_URL ||
  'https://generativelanguage.googleapis.com/v1beta/decisions';
const DEFAULT_MODEL = process.env.GEMINI_DECISION_MODEL || 'gemini-decision-2';
const MAX_BODY_BYTES = 16 * 1024 * 1024; // 16 MB for multimodal photo payloads
const NO_MATCH_KEY = 'zzz_no_match';

// Load baseline 100-experience cloud manifest from bundled JSON.
const manifestPath = path.join(__dirname, 'data', 'moments_manifest.json');
const baseManifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));

// Optional runtime cloud-injected moments (for dynamic hot updates without app releases).
const runtimeDeltaMoments = [];

const SOLAR_ECLIPSE_DELTA = {
  id: 'exp_101_solar_eclipse',
  title: '环食天幕',
  subtitle: 'SOLAR RING ECLIPSE',
  rarity: 'prismatic',
  poeticInscription:
    '白昼骤然坠入星辰微光，一枚燃烧的金色指环高悬穹顶，万物屏息三分钟。',
  albedoAsset: 'assets/badges/aurora_epiphany_albedo.png',
  normalAsset: 'assets/badges/aurora_epiphany_normal.png',
  semanticPrompt: '第一次亲眼看见日全食、日环食、金环日食或罕见天象奇观。',
  keywords: ['日全食', '日环食', '金环', '天象', 'solar eclipse', 'eclipse'],
  visualCues: ['mountain_dawn', 'sea_sunset'],
  weight: 1.48,
  isCloudInjected: true,
};

function getActiveManifest(includeDelta = false) {
  const moments = [...baseManifest.moments, ...runtimeDeltaMoments];
  if (
    includeDelta &&
    !moments.some((m) => m.id === SOLAR_ECLIPSE_DELTA.id)
  ) {
    moments.push(SOLAR_ECLIPSE_DELTA);
  }
  const hasDelta = moments.length > baseManifest.moments.length;
  return {
    manifestVersion: hasDelta
      ? `${baseManifest.manifestVersion}+delta.${moments.length}`
      : baseManifest.manifestVersion,
    updatedAt: new Date().toISOString(),
    moments,
  };
}

function sendJson(res, statusCode, payload, extraHeaders = {}) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, x-goog-api-key',
    'Cache-Control': 'no-store',
    ...extraHeaders,
  });
  res.end(body);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(Object.assign(new Error('Payload too large'), { status: 413 }));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      try {
        const raw = Buffer.concat(chunks).toString('utf8').trim();
        resolve(raw ? JSON.parse(raw) : {});
      } catch {
        reject(Object.assign(new Error('Invalid JSON payload'), { status: 400 }));
      }
    });
    req.on('error', (err) => reject(err));
  });
}

function resolveApiKey(req) {
  // On standard GCP (BYOP) projects, GEMINI_API_KEY can be mounted via Secret Manager.
  // On Starter Tier (no Secret Manager), the client forwards x-goog-api-key over HTTPS.
  const serverKey = (process.env.GEMINI_API_KEY || '').trim();
  const headerKey = String(req.headers['x-goog-api-key'] || '').trim();
  return serverKey || headerKey;
}

async function callUpstreamDecisions(apiKey, requestPayload) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 15000);
  try {
    const upstreamRes = await fetch(UPSTREAM_DECISIONS_URL, {
      method: 'POST',
      headers: {
        'x-goog-api-key': apiKey,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(requestPayload),
      signal: controller.signal,
    });
    const text = await upstreamRes.text();
    let parsed;
    try {
      parsed = JSON.parse(text);
    } catch {
      parsed = { raw: text };
    }
    return { status: upstreamRes.status, data: parsed };
  } finally {
    clearTimeout(timer);
  }
}

function buildEvaluateRequest(body, catalog) {
  const caption = String(body.caption || '').trim();
  const capturedAt = body.capturedAt || new Date().toISOString();
  const inputBlocks = [
    {
      type: 'text',
      text: `记录时间: ${capturedAt}\n用户配文: ${caption || '(无配文，仅照片)'}`,
    },
  ];

  if (typeof body.imageBase64 === 'string' && body.imageBase64.trim()) {
    inputBlocks.push({
      type: 'image',
      data: body.imageBase64.trim(),
      mime_type:
        typeof body.mimeType === 'string' && body.mimeType.startsWith('image/')
          ? body.mimeType
          : 'image/jpeg',
      resolution: 'low',
    });
  }

  const choiceCriteria = {};
  for (const moment of catalog.slice(0, 254)) {
    choiceCriteria[moment.id] = `${moment.title}：${moment.semanticPrompt}`;
  }
  choiceCriteria[NO_MATCH_KEY] =
    '本次照片与配文仅为普通琐碎日常，没有明确契合上述任何一项人生体验。';

  return {
    model: DEFAULT_MODEL,
    input: inputBlocks,
    questions: {
      is_life_moment: {
        type: 'noul',
        instructions:
          '判断这张照片和用户配文是否真实记录了某种值得珍藏的人生体验（如第一次学会走路、第一次坐飞机/高铁/吃雪糕、第一次到某地标景点、自然奇观、成长里程碑、深刻情感或艺术触动）。',
        criteria: {
          true_description:
            '明确记录了某种人生初次体验、远行景点、天象奇观、重要成长节点或深沉情感瞬间。',
          false_description:
            '普通的买菜、琐碎流水账、无特殊纪念意义或与体验清单明显无关的日常。',
        },
      },
      matched_moment: {
        type: 'choice',
        instructions: `综合照片视觉画面与文字内容，选出最精准匹配的一项人生体验；若都不符合，选择 ${NO_MATCH_KEY}。`,
        criteria: choiceCriteria,
      },
    },
  };
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
  const pathname = url.pathname;

  if (req.method === 'OPTIONS') {
    res.writeHead(204, {
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type, x-goog-api-key',
    });
    res.end();
    return;
  }

  try {
    // Health & service metadata
    if (req.method === 'GET' && (pathname === '/' || pathname === '/health')) {
      const manifest = getActiveManifest(false);
      sendJson(res, 200, {
        service: 'vestige-life-camera-api',
        app: '岁印 · VESTIGE',
        status: 'ok',
        model: DEFAULT_MODEL,
        manifestVersion: manifest.manifestVersion,
        serverKeyConfigured: Boolean((process.env.GEMINI_API_KEY || '').trim()),
        endpoints: {
          health: '/health',
          moments: '/api/v1/moments',
          decisions: '/api/v1/decisions',
          evaluate: '/api/v1/evaluate',
        },
      });
      return;
    }

    // Cloud-controlled life experiences manifest
    if (req.method === 'GET' && pathname === '/api/v1/moments') {
      const includeDelta =
        url.searchParams.get('delta') === '1' ||
        url.searchParams.get('includeDelta') === '1';
      sendJson(res, 200, getActiveManifest(includeDelta));
      return;
    }

    // Dynamic cloud delta trigger (adds seasonal experience #101 or custom moment)
    if (req.method === 'POST' && pathname === '/api/v1/moments/delta') {
      const body = await readJsonBody(req);
      const spec =
        body && body.id && body.title ? body : SOLAR_ECLIPSE_DELTA;
      if (!runtimeDeltaMoments.some((m) => m.id === spec.id)) {
        runtimeDeltaMoments.push({ ...spec, isCloudInjected: true });
      }
      sendJson(res, 200, {
        ok: true,
        manifest: getActiveManifest(false),
      });
      return;
    }

    // Drop-in wire-compatible proxy for Google Gemini Decision 2 (`v1beta/decisions`)
    if (req.method === 'POST' && pathname === '/api/v1/decisions') {
      const apiKey = resolveApiKey(req);
      if (!apiKey) {
        sendJson(res, 401, {
          error: {
            code: 401,
            message:
              'Missing Gemini API key. Provide x-goog-api-key header or configure Secret Manager GEMINI_API_KEY.',
          },
        });
        return;
      }

      const payload = await readJsonBody(req);
      if (!payload.model) {
        payload.model = DEFAULT_MODEL;
      }
      const upstream = await callUpstreamDecisions(apiKey, payload);
      sendJson(res, upstream.status, upstream.data);
      return;
    }

    // High-level server-side evaluation using the active cloud catalog + Gemini Decision 2
    if (req.method === 'POST' && pathname === '/api/v1/evaluate') {
      const apiKey = resolveApiKey(req);
      if (!apiKey) {
        sendJson(res, 401, {
          error: {
            code: 401,
            message:
              'Missing Gemini API key. Provide x-goog-api-key header or configure Secret Manager GEMINI_API_KEY.',
          },
        });
        return;
      }

      const body = await readJsonBody(req);
      const manifest = getActiveManifest(false);
      const reqPayload = buildEvaluateRequest(body, manifest.moments);
      const upstream = await callUpstreamDecisions(apiKey, reqPayload);
      if (upstream.status < 200 || upstream.status >= 300) {
        sendJson(res, upstream.status, upstream.data);
        return;
      }

      const answers = upstream.data?.answers || {};
      const isMomentProb = Number(answers?.is_life_moment?.noul ?? 0);
      const chosenId = String(answers?.matched_moment?.choice ?? NO_MATCH_KEY);
      const choiceConf = Number(answers?.matched_moment?.confidence ?? 0);
      const shouldTrigger =
        chosenId !== NO_MATCH_KEY &&
        ((isMomentProb >= 0.48 && choiceConf >= 0.3) || choiceConf >= 0.62);

      const matchedMoment = shouldTrigger
        ? manifest.moments.find((m) => m.id === chosenId) || null
        : null;

      sendJson(res, 200, {
        triggered: Boolean(matchedMoment),
        isMomentProb,
        confidence: matchedMoment ? choiceConf : isMomentProb,
        momentId: matchedMoment ? matchedMoment.id : null,
        matchedMoment,
        manifestVersion: manifest.manifestVersion,
      });
      return;
    }

    sendJson(res, 404, { error: { code: 404, message: 'Not Found' } });
  } catch (err) {
    const status = err?.status || 500;
    sendJson(res, status, {
      error: {
        code: status,
        message: err?.message || 'Internal Server Error',
      },
    });
  }
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`vestige-life-camera-api listening on :${PORT}`);
});
