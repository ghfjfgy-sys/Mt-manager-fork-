# SciWrite Lab AI API

The Android assistant calls the Cloudflare Worker deployed separately from the APK.

- Worker: `sciwrite-lab-ai`
- Base URL: `https://sciwrite-lab-ai.nasmeimad.workers.dev`
- Health check: `GET /health`
- Chat endpoint: `POST /api/chat`
- Model: `@cf/meta/llama-3.1-8b-instruct`
- Binding: Workers AI binding named `AI`

Example request:

```json
{"message":"اشرح لي ما هو التواصل العلمي","history":[]}
```

The response contains `reply` and `model`. No Cloudflare API token is shipped in the Android application.

## Security note

The endpoint is publicly reachable so the Android app can call it without embedding a server secret in the APK. The current first version validates input size and request shape, but it does not yet include per-user authentication or robust rate limiting. Add those controls before broad public distribution to protect the account's AI quota.
