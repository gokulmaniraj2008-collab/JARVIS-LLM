# JARVIS-LLM API

## Production architecture

- Frontend: GitHub Pages (docs/web/)
- API: Vercel Python Function (api/index.py)
- Database: Neon PostgreSQL, isolated schema jarvis_llm
- AI providers: Gemini, Groq, or an OpenAI-compatible endpoint (server-side only)

## Local API

Install API dependencies and set the same environment variables used in production:

    pip install -r requirements.txt
    uvicorn api.index:app --host 127.0.0.1 --port 8000

The local API is available under /api, for example http://127.0.0.1:8000/api/health.

## Vercel environment variables

Required:
- DATABASE_URL: Neon connection string for restricted jarvis_llm_app role.
- JARVIS_API_TOKEN: long random bearer token used by the browser client.

Add at least one server-side AI provider key:
- GEMINI_API_KEY (optional GEMINI_MODEL, default gemini-2.5-flash)
- GROQ_API_KEY (optional GROQ_MODEL, default llama-3.3-70b-versatile)
- Or JARVIS_LLM_API_KEY, JARVIS_LLM_BASE_URL, and JARVIS_LLM_MODEL for an OpenAI-compatible endpoint.

AI_PROVIDER=auto tries configured providers in this order: Gemini, Groq, then OpenAI-compatible endpoint. Set it to gemini, groq, or openai_compatible to force one provider. Keys stay in Vercel and are never sent to the browser.

## Database

The migration is in database/schema.sql. It creates the isolated jarvis_llm schema with conversations, messages, and memories. It does not modify the existing public approval or memory tables.

## API endpoints

- GET /api/health — non-secret service status
- POST /api/chat — AI reply and persistent conversation history
- GET /api/history — recent conversations
- GET /api/history?conversation_id=UUID — messages in a conversation
- POST /api/memory — save a persistent memory
- GET /api/memory?q=keyword — retrieve memories
- DELETE /api/memory/{id} — delete one memory

All routes except health require Authorization: Bearer JARVIS_API_TOKEN.

## Training the from-scratch model

The educational PyTorch model remains in this repository. Install its additional dependency separately:

    pip install -r requirements-train.txt
    python train.py

The hosted Gemini/Groq provider is the practical chat backend while the small from-scratch model is being trained and evaluated; it is not represented as a trained foundation model.
