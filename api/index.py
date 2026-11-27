"""Production JARVIS-LLM API for Vercel + Neon Postgres."""
from __future__ import annotations

import hmac
import json
import os
import urllib.error
import urllib.request
import uuid
from typing import Optional

import psycopg
from psycopg.rows import dict_row
from fastapi import Depends, FastAPI, Header, HTTPException, Query
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

app = FastAPI(title="JARVIS-LLM API", version="1.0.0")
app.add_middleware(
    CORSMiddleware,
    allow_origins=["https://gokulmaniraj2008-collab.github.io"],
    allow_origin_regex=r"https://.*\\.vercel\\.app",
    allow_credentials=False,
    allow_methods=["GET", "POST", "DELETE", "OPTIONS"],
    allow_headers=["Authorization", "Content-Type"],
)

USER_ID = os.getenv("JARVIS_USER_ID", "owner")


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=4000)
    conversation_id: Optional[str] = None
    language: str = Field(default="en", pattern="^(en|ta|tanglish)$")


class MemoryRequest(BaseModel):
    note: str = Field(min_length=1, max_length=4000)


def authorize(authorization: Optional[str] = Header(default=None)):
    expected_token = os.getenv("JARVIS_API_TOKEN", "")
    if not expected_token:
        raise HTTPException(status_code=503, detail="Backend authentication is not configured.")
    expected = "Bearer " + expected_token
    if not authorization or not hmac.compare_digest(authorization, expected):
        raise HTTPException(status_code=401, detail="Invalid or missing API token.")
    return True


def db():
    url = os.getenv("DATABASE_URL") or os.getenv("JARVIS_DATABASE_URL")
    if not url:
        raise HTTPException(status_code=503, detail="Neon database is not configured.")
    try:
        return psycopg.connect(url, row_factory=dict_row, connect_timeout=8)
    except Exception as exc:
        raise HTTPException(status_code=503, detail="Database connection failed.") from exc


def ai_status():
    return {
        "gemini": bool(os.getenv("GEMINI_API_KEY")),
        "groq": bool(os.getenv("GROQ_API_KEY")),
        "openai_compatible": bool(os.getenv("JARVIS_LLM_API_KEY") and os.getenv("JARVIS_LLM_BASE_URL")),
    }


def _gemini(messages, language):
    key = os.getenv("GEMINI_API_KEY")
    if not key:
        raise RuntimeError("Gemini key is not configured")
    model = os.getenv("GEMINI_MODEL", "gemini-2.5-flash")
    system = (
        "You are JARVIS, a helpful multilingual AI assistant. Be accurate, honest, concise, "
        "and explain uncertainty. Never claim to have used tools you did not use. "
        + {"en": "Reply in clear English.", "ta": "Reply in natural Tamil.", "tanglish": "Reply in natural Tamil-English Tanglish."}[language]
    )
    contents = []
    for role, content in messages:
        contents.append({"role": "model" if role == "assistant" else "user", "parts": [{"text": content}]})
    payload = {"systemInstruction": {"parts": [{"text": system}]}, "contents": contents,
               "generationConfig": {"temperature": 0.7, "maxOutputTokens": 1200}}
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={key}"
    request = urllib.request.Request(url, data=json.dumps(payload).encode(), headers={"Content-Type": "application/json"}, method="POST")
    with urllib.request.urlopen(request, timeout=35) as response:
        data = json.loads(response.read().decode())
    return data["candidates"][0]["content"]["parts"][0]["text"], "gemini:" + model


def _openai_compatible(messages, language, provider):
    if provider == "groq":
        key = os.getenv("GROQ_API_KEY")
        base = "https://api.groq.com/openai/v1"
        model = os.getenv("GROQ_MODEL", "llama-3.3-70b-versatile")
    else:
        key = os.getenv("JARVIS_LLM_API_KEY")
        base = os.getenv("JARVIS_LLM_BASE_URL", "").rstrip("/")
        model = os.getenv("JARVIS_LLM_MODEL", "")
    if not key or not base or not model:
        raise RuntimeError(provider + " is not configured")
    system = (
        "You are JARVIS, a helpful multilingual AI assistant. Be accurate, honest, concise, "
        "and explain uncertainty. Never claim to have used tools you did not use. "
        + {"en": "Reply in clear English.", "ta": "Reply in natural Tamil.", "tanglish": "Reply in natural Tamil-English Tanglish."}[language]
    )
    body = {"model": model, "messages": [{"role": "system", "content": system}] +
            [{"role": role, "content": content} for role, content in messages],
            "temperature": 0.7, "max_tokens": 1200}
    request = urllib.request.Request(base + "/chat/completions", data=json.dumps(body).encode(),
                                     headers={"Authorization": "Bearer " + key, "Content-Type": "application/json"}, method="POST")
    with urllib.request.urlopen(request, timeout=35) as response:
        data = json.loads(response.read().decode())
    return data["choices"][0]["message"]["content"], provider + ":" + model


def generate_reply(messages, language):
    choice = os.getenv("AI_PROVIDER", "auto").lower()
    errors = []
    providers = [choice] if choice in ("gemini", "groq", "openai_compatible") else ["gemini", "groq", "openai_compatible"]
    for provider in providers:
        try:
            if provider == "gemini":
                return _gemini(messages, language)
            return _openai_compatible(messages, language, provider)
        except (urllib.error.URLError, urllib.error.HTTPError, KeyError, IndexError, ValueError, RuntimeError, TimeoutError) as exc:
            errors.append(provider + ": " + type(exc).__name__)
    if not any(ai_status().values()):
        raise HTTPException(status_code=503, detail="No AI provider is connected. Add GEMINI_API_KEY or GROQ_API_KEY in Vercel Environment Variables.")
    raise HTTPException(status_code=502, detail="All configured AI providers failed (" + "; ".join(errors) + "). Check provider keys and model settings.")


@app.get("/api/health")
@app.get("/health")
def health():
    return {"status": "ok", "database_configured": bool(os.getenv("DATABASE_URL") or os.getenv("JARVIS_DATABASE_URL")),
            "api_token_configured": bool(os.getenv("JARVIS_API_TOKEN")), "ai_providers": ai_status()}


@app.post("/api/chat", dependencies=[Depends(authorize)])
@app.post("/chat", dependencies=[Depends(authorize)])
def chat(body: ChatRequest):
    message = body.message.strip()
    if not message:
        raise HTTPException(status_code=422, detail="Message cannot be empty.")
    try:
        conv_id = uuid.UUID(body.conversation_id) if body.conversation_id else uuid.uuid4()
    except ValueError as exc:
        raise HTTPException(status_code=422, detail="Invalid conversation ID.") from exc

    with db() as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT id FROM jarvis_llm.conversations WHERE id=%s AND user_id=%s", (conv_id, USER_ID))
            exists = cur.fetchone()
            if not exists:
                conv_id = uuid.uuid4()
                cur.execute("INSERT INTO jarvis_llm.conversations(id,user_id,title) VALUES (%s,%s,%s)",
                            (conv_id, USER_ID, message[:90]))
            cur.execute("INSERT INTO jarvis_llm.messages(conversation_id,user_id,role,content) VALUES (%s,%s,'user',%s)",
                        (conv_id, USER_ID, message))
            cur.execute("UPDATE jarvis_llm.conversations SET updated_at=NOW() WHERE id=%s", (conv_id,))
            cur.execute("SELECT role,content FROM jarvis_llm.messages WHERE conversation_id=%s AND user_id=%s ORDER BY id DESC LIMIT 12",
                        (conv_id, USER_ID))
            history = list(reversed(cur.fetchall()))
        reply, provider = generate_reply([(row["role"], row["content"]) for row in history], body.language)
        with conn.cursor() as cur:
            cur.execute("INSERT INTO jarvis_llm.messages(conversation_id,user_id,role,content,provider) VALUES (%s,%s,'assistant',%s,%s)",
                        (conv_id, USER_ID, reply, provider))
            cur.execute("UPDATE jarvis_llm.conversations SET updated_at=NOW() WHERE id=%s", (conv_id,))
    return {"response": reply, "provider": provider, "conversation_id": str(conv_id)}


@app.get("/api/history", dependencies=[Depends(authorize)])
@app.get("/history", dependencies=[Depends(authorize)])
def history(conversation_id: Optional[str] = None):
    with db() as conn, conn.cursor() as cur:
        if conversation_id:
            try:
                cid = uuid.UUID(conversation_id)
            except ValueError as exc:
                raise HTTPException(status_code=422, detail="Invalid conversation ID.") from exc
            cur.execute("SELECT role,content,provider,created_at FROM jarvis_llm.messages WHERE conversation_id=%s AND user_id=%s ORDER BY id",
                        (cid, USER_ID))
            rows = cur.fetchall()
            return {"messages": [{**row, "created_at": row["created_at"].isoformat()} for row in rows]}
        cur.execute("SELECT id,title,created_at,updated_at FROM jarvis_llm.conversations WHERE user_id=%s ORDER BY updated_at DESC LIMIT 20", (USER_ID,))
        rows = cur.fetchall()
        return {"conversations": [{**row, "id": str(row["id"]), "created_at": row["created_at"].isoformat(), "updated_at": row["updated_at"].isoformat()} for row in rows]}


@app.post("/api/memory", dependencies=[Depends(authorize)])
@app.post("/memory", dependencies=[Depends(authorize)])
def add_memory(body: MemoryRequest):
    with db() as conn, conn.cursor() as cur:
        cur.execute("INSERT INTO jarvis_llm.memories(user_id,note) VALUES (%s,%s) RETURNING id,created_at", (USER_ID, body.note.strip()))
        row = cur.fetchone()
    return {"result": "Saved to your Neon database.", "id": row["id"], "created_at": row["created_at"].isoformat()}


@app.get("/api/memory", dependencies=[Depends(authorize)])
@app.get("/memory", dependencies=[Depends(authorize)])
def get_memory(q: str = Query(default="", max_length=300)):
    with db() as conn, conn.cursor() as cur:
        if q.strip():
            cur.execute("SELECT id,note,created_at FROM jarvis_llm.memories WHERE user_id=%s AND note ILIKE %s ORDER BY id DESC LIMIT 30",
                        (USER_ID, "%" + q.strip() + "%"))
        else:
            cur.execute("SELECT id,note,created_at FROM jarvis_llm.memories WHERE user_id=%s ORDER BY id DESC LIMIT 30", (USER_ID,))
        rows = cur.fetchall()
    return {"memories": "\\n".join(f"[{r['id']}] {r['note']} ({r['created_at'].isoformat()})" for r in rows),
            "items": [{**r, "created_at": r["created_at"].isoformat()} for r in rows]}


@app.delete("/api/memory/{memory_id}", dependencies=[Depends(authorize)])
@app.delete("/memory/{memory_id}", dependencies=[Depends(authorize)])
def delete_memory(memory_id: int):
    with db() as conn, conn.cursor() as cur:
        cur.execute("DELETE FROM jarvis_llm.memories WHERE id=%s AND user_id=%s", (memory_id, USER_ID))
        deleted = cur.rowcount
    if not deleted:
        raise HTTPException(status_code=404, detail="Memory not found.")
    return {"result": "Memory deleted."}
