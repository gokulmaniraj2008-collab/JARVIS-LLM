# JARVIS-LLM API

Install and start locally:

```bash
pip install -r requirements-api.txt
uvicorn api_server:app --host 127.0.0.1 --port 8000
```

Open `http://127.0.0.1:8000/docs` for interactive API documentation.

Endpoints:
- `GET /health` — server/checkpoint status
- `POST /chat` — generate text from the local checkpoint
- `POST /memory` — save a note
- `GET /memory?q=keyword` — retrieve notes
- `DELETE /memory/{id}` — delete a note
- `POST /calculate` — evaluate basic arithmetic
- `POST /search` — optional DuckDuckGo search (install `requirements-search.txt`)

Example JSON for `/chat`:

```json
{"message":"Vanakkam JARVIS"}
```

For any non-local deployment, set a long random `JARVIS_API_TOKEN`; send it as `Authorization: Bearer YOUR_TOKEN` and put the API behind HTTPS. Do not expose this development API directly to the public internet. The `/health` endpoint intentionally reports only non-sensitive status. Memory is stored in the local SQLite database configured by `JARVIS_MEMORY_DB`.

**Model limitation:** this API calls the experimental randomly initialized/trained byte-level model. It does not provide reliable instruction following or ChatGPT-level reasoning. Tool endpoints are separate deterministic features.
