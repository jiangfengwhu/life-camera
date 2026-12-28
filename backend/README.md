# Vestige Cloud Run Backend (`vestige-life-camera-api`)

Zero-dependency **Node.js 22** Cloud Run service powering:

1. **Dynamic Cloud-Controlled Life Experiences Catalog (`GET /api/v1/moments`)**
   - Serves the curated 100-experience catalog (`data/moments_manifest.json`) dynamically without shipping a new mobile binary.
   - Supports live cloud delta injection (`POST /api/v1/moments/delta` or `?delta=1`) for seasonal/rare experiences such as `#101 环食天幕`.
2. **Google Gemini Decision 2 Gateway (`POST /api/v1/decisions` & `POST /api/v1/evaluate`)**
   - Proxies multimodal photo + caption evaluations to `https://generativelanguage.googleapis.com/v1beta/decisions` (`model: "gemini-decision-2"`).
   - Reads `GEMINI_API_KEY` from Cloud Secret Manager when mounted on a standard GCP project, or securely forwards the client's `x-goog-api-key` header over HTTPS when running on Starter Tier (never stores plaintext secrets in env vars or Git).

## Local Run

```bash
cd backend
npm start
```
