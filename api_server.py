"""JARVIS-LLM HTTP API.

Local development: uvicorn api_server:app --host 127.0.0.1 --port 8000
For network exposure set JARVIS_API_TOKEN to a long random secret and use HTTPS
at a trusted reverse proxy. Never expose this development server directly.
"""
from __future__ import annotations

import hmac
import os
from pathlib import Path
from typing import Optional

from fastapi import Depends, FastAPI, Header, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

import assistant

app = FastAPI(title="JARVIS-LLM API", version="0.1.0")
app.add_middleware(
    CORSMiddleware,
    allow_origins=["https://gokulmaniraj2008-collab.github.io"],
    allow_credentials=False,
    allow_methods=["GET", "POST", "DELETE", "OPTIONS"],
    allow_headers=["Authorization", "Content-Type"],
)
API_TOKEN = os.environ.get("JARVIS_API_TOKEN", "")
CHECKPOINT = os.environ.get("JARVIS_CHECKPOINT", "checkpoints/latest.pt")


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=4000)


class MemoryRequest(BaseModel):
    note: str = Field(min_length=1, max_length=4000)


class SearchRequest(BaseModel):
    query: str = Field(min_length=2, max_length=500)


def authorize(authorization: Optional[str] = Header(default=None)):
    # Local-only mode when no token is configured; external deployment must set one.
    if not API_TOKEN:
        return True
    expected = f"Bearer {API_TOKEN}"
    if not authorization or not hmac.compare_digest(authorization, expected):
        raise HTTPException(status_code=401, detail="Invalid or missing bearer token")
    return True


@app.get("/health")
def health():
    return {
        "status": "ok",
        "model_checkpoint_available": Path(CHECKPOINT).is_file(),
        "model_warning": "A tiny from-scratch checkpoint is experimental, not ChatGPT-level.",
    }


@app.post("/chat", dependencies=[Depends(authorize)])
def chat(body: ChatRequest):
    text = assistant.generate_local(body.message, CHECKPOINT)
    return {"response": text, "model": "JARVIS-LLM-local", "experimental": True}


@app.post("/memory", dependencies=[Depends(authorize)])
def add_memory(body: MemoryRequest):
    return {"result": assistant.remember(body.note)}


@app.get("/memory", dependencies=[Depends(authorize)])
def get_memory(q: str = ""):
    return {"memories": assistant.recall(q)}


@app.delete("/memory/{memory_id}", dependencies=[Depends(authorize)])
def delete_memory(memory_id: int):
    return {"result": assistant.forget(memory_id)}


@app.post("/calculate", dependencies=[Depends(authorize)])
def calculate(body: MemoryRequest):
    return {"result": assistant.calculate(body.note)}


@app.post("/search", dependencies=[Depends(authorize)])
def search(body: SearchRequest):
    return {"results": assistant.web_search(body.query)}
