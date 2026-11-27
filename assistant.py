"""JARVIS assistant shell: local memory, calculator, optional web search, and local LLM.

The randomly initialized language model is not a reliable reasoning engine yet.
This shell adds explicit tools around it; tools do not magically train intelligence.
"""
from __future__ import annotations

import argparse
import ast
import json
import os
import sqlite3
from pathlib import Path

DB_PATH = Path(os.environ.get("JARVIS_MEMORY_DB", "data/jarvis_memory.sqlite3"))


def connect():
    DB_PATH.parent.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(DB_PATH)
    db.execute("""CREATE TABLE IF NOT EXISTS memories (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        note TEXT NOT NULL,
        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
    )""")
    db.commit()
    return db


def remember(note: str) -> str:
    note = note.strip()
    if not note:
        return "Please provide something to remember."
    with connect() as db:
        db.execute("INSERT INTO memories(note) VALUES (?)", (note,))
    return "Saved to local memory."


def recall(query: str = "") -> str:
    with connect() as db:
        if query.strip():
            rows = db.execute(
                "SELECT id, note, created_at FROM memories WHERE note LIKE ? ORDER BY id DESC LIMIT 10",
                (f"%{query.strip()}%",),
            ).fetchall()
        else:
            rows = db.execute(
                "SELECT id, note, created_at FROM memories ORDER BY id DESC LIMIT 10"
            ).fetchall()
    if not rows:
        return "No matching memories."
    return "\\n".join(f"[{row[0]}] {row[1]} ({row[2]})" for row in rows)


def forget(memory_id: int) -> str:
    with connect() as db:
        cursor = db.execute("DELETE FROM memories WHERE id = ?", (memory_id,))
        db.commit()
    return "Memory deleted." if cursor.rowcount else "Memory ID not found."


_ALLOWED_BINOPS = {
    ast.Add: lambda a, b: a + b,
    ast.Sub: lambda a, b: a - b,
    ast.Mult: lambda a, b: a * b,
    ast.Div: lambda a, b: a / b,
    ast.FloorDiv: lambda a, b: a // b,
    ast.Mod: lambda a, b: a % b,
    ast.Pow: lambda a, b: a ** b,
}
_ALLOWED_UNARY = {ast.UAdd: lambda x: x, ast.USub: lambda x: -x}


def _eval_math(node):
    if isinstance(node, ast.Expression):
        return _eval_math(node.body)
    if isinstance(node, ast.Constant) and type(node.value) in (int, float):
        return node.value
    if isinstance(node, ast.BinOp) and type(node.op) in _ALLOWED_BINOPS:
        left, right = _eval_math(node.left), _eval_math(node.right)
        if isinstance(node.op, ast.Pow) and abs(right) > 10:
            raise ValueError("Exponent is too large.")
        return _ALLOWED_BINOPS[type(node.op)](left, right)
    if isinstance(node, ast.UnaryOp) and type(node.op) in _ALLOWED_UNARY:
        return _ALLOWED_UNARY[type(node.op)](_eval_math(node.operand))
    raise ValueError("Only basic arithmetic is allowed.")


def calculate(expression: str) -> str:
    try:
        result = _eval_math(ast.parse(expression, mode="eval"))
        return str(result)
    except (SyntaxError, ValueError, ZeroDivisionError, OverflowError) as exc:
        return f"Cannot calculate: {exc}"


def web_search(query: str) -> str:
    """Optional search adapter; install ddgs and ensure internet access."""
    try:
        from ddgs import DDGS
    except ImportError:
        return "Web search is not installed. Install requirements-search.txt to enable it."
    try:
        results = DDGS().text(query, max_results=5)
        rows = list(results)
    except Exception as exc:
        return f"Web search failed: {exc}"
    if not rows:
        return "No search results found."
    return "\\n".join(
        f"- {item.get('title', 'Result')}: {item.get('body', '')} {item.get('href', '')}"
        for item in rows
    )


def generate_local(prompt: str, checkpoint: str) -> str:
    import torch
    from config import Config
    from model import JARVISLLM
    from tokenizer import ByteTokenizer

    if not Path(checkpoint).is_file():
        return "No trained checkpoint found. Train the model first."
    payload = torch.load(checkpoint, map_location="cpu", weights_only=False)
    saved = payload.get("config", {})
    cfg = Config()
    for key, value in saved.items():
        if hasattr(cfg, key):
            setattr(cfg, key, value)
    model = JARVISLLM(
        cfg.vocab_size, cfg.block_size, cfg.n_embd,
        cfg.n_head, cfg.n_layer, cfg.dropout
    )
    model.load_state_dict(payload["model"])
    model.eval()
    tokenizer = ByteTokenizer()
    ids = tokenizer.encode(prompt)[-cfg.block_size:]
    if not ids:
        ids = [32]
    context = torch.tensor([ids], dtype=torch.long)
    with torch.no_grad():
        output = model.generate(context, max_new_tokens=160, temperature=0.8, top_k=40)
    return tokenizer.decode(output[0].tolist())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--checkpoint", default="checkpoints/latest.pt")
    args = parser.parse_args()
    print("JARVIS local assistant | commands: /remember, /memory, /forget, /calc, /search, /quit")
    print("Note: the from-scratch model is experimental and may generate incorrect text.")
    while True:
        try:
            message = input("\\nYou: ").strip()
        except (EOFError, KeyboardInterrupt):
            print("\\nGoodbye.")
            break
        if not message:
            continue
        if message in ("/quit", "/exit"):
            break
        if message.startswith("/remember "):
            print("JARVIS:", remember(message[len("/remember "):]))
        elif message == "/memory" or message.startswith("/memory "):
            query = message[len("/memory"):].strip()
            print("JARVIS:", recall(query))
        elif message.startswith("/forget "):
            try:
                print("JARVIS:", forget(int(message.split(maxsplit=1)[1])))
            except ValueError:
                print("JARVIS: Usage: /forget MEMORY_ID")
        elif message.startswith("/calc "):
            print("JARVIS:", calculate(message[len("/calc "):]))
        elif message.startswith("/search "):
            print("JARVIS:", web_search(message[len("/search "):]))
        else:
            print("JARVIS:", generate_local(message, args.checkpoint))


if __name__ == "__main__":
    main()
