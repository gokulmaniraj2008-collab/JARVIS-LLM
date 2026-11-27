"""Evaluate a trained checkpoint on separate English, Tamil and Tanglish holdout files.

Example:
python evaluate.py --english data/validation/english.txt --tamil data/validation/tamil.txt --tanglish data/validation/tanglish.txt

Keep these validation files separate from data/train.txt. Results are byte-level
cross-entropy/perplexity, useful for tracking progress but not a human-quality score.
"""
import argparse
import math
from pathlib import Path

import torch
import torch.nn.functional as F

from model import JARVISLLM
from tokenizer import ByteTokenizer


def evaluate_file(model, tokenizer, path, block_size, device):
    text = Path(path).read_text(encoding="utf-8")
    tokens = tokenizer.encode(text)
    if len(tokens) < 2:
        raise ValueError(f"{path} must contain at least two UTF-8 bytes")

    total_loss = 0.0
    total_tokens = 0
    model.eval()
    with torch.no_grad():
        # Non-overlapping target chunks; each chunk has its preceding byte context.
        for start in range(0, len(tokens) - 1, block_size):
            end = min(start + block_size + 1, len(tokens))
            chunk = torch.tensor(tokens[start:end], dtype=torch.long, device=device)
            x = chunk[:-1].unsqueeze(0)
            y = chunk[1:].unsqueeze(0)
            logits, _ = model(x)
            loss_sum = F.cross_entropy(
                logits.reshape(-1, logits.size(-1)),
                y.reshape(-1),
                reduction="sum",
            )
            total_loss += loss_sum.item()
            total_tokens += y.numel()

    mean_loss = total_loss / total_tokens
    # Clamp only the exponent to avoid numeric overflow in the display.
    perplexity = math.exp(min(mean_loss, 80.0))
    return len(tokens), total_tokens, mean_loss, perplexity


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--checkpoint", default="checkpoints/latest.pt")
    parser.add_argument("--english", required=True, help="English holdout UTF-8 text file")
    parser.add_argument("--tamil", required=True, help="Tamil-script holdout UTF-8 text file")
    parser.add_argument("--tanglish", required=True, help="Tanglish holdout UTF-8 text file")
    args = parser.parse_args()

    device = "cuda" if torch.cuda.is_available() else "cpu"
    checkpoint = torch.load(args.checkpoint, map_location=device)
    cfg = checkpoint["config"]
    model = JARVISLLM(
        cfg["vocab_size"], cfg["block_size"], cfg["n_embd"],
        cfg["n_head"], cfg["n_layer"], cfg["dropout"],
    ).to(device)
    model.load_state_dict(checkpoint["model"])
    tokenizer = ByteTokenizer()

    print(f"Checkpoint: {args.checkpoint}")
    print(f"Device: {device}")
    print("Metric: byte-level validation cross-entropy and perplexity")
    for language, path in (
        ("English", args.english),
        ("Tamil", args.tamil),
        ("Tanglish", args.tanglish),
    ):
        count, targets, loss, perplexity = evaluate_file(
            model, tokenizer, path, cfg["block_size"], device
        )
        print(
            f"{language:8s} | bytes: {count:8,d} | predicted bytes: {targets:8,d} "
            f"| loss: {loss:.4f} | perplexity: {perplexity:.2f}"
        )


if __name__ == "__main__":
    main()
