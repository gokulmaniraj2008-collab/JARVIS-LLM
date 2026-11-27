"""Quick CPU smoke test for tokenizer, Transformer forward pass, and generation.

Run: python smoke_test.py
This does not train the model or require a dataset/checkpoint.
"""
import torch

from model import JARVISLLM
from tokenizer import ByteTokenizer


def main():
    torch.manual_seed(42)
    tokenizer = ByteTokenizer()
    samples = [
        "Hello, JARVIS!",
        "வணக்கம், ஜார்விஸ்!",
        "Vanakkam, epdi irukke?",
    ]

    for sample in samples:
        restored = tokenizer.decode(tokenizer.encode(sample))
        assert restored == sample, f"Tokenizer round-trip failed: {sample!r}"

    model = JARVISLLM(
        vocab_size=256,
        block_size=64,
        n_embd=32,
        n_head=4,
        n_layer=2,
        dropout=0.0,
    )
    model.eval()

    batch = torch.randint(0, 256, (2, 24), dtype=torch.long)
    targets = torch.randint(0, 256, (2, 24), dtype=torch.long)
    logits, loss = model(batch, targets)

    assert logits.shape == (2, 24, 256), f"Unexpected logits shape: {logits.shape}"
    assert loss is not None and torch.isfinite(loss), "Model loss is not finite"

    prompt = torch.tensor([tokenizer.encode("Vanakkam")], dtype=torch.long)
    generated = model.generate(prompt, max_new_tokens=5, top_k=10)
    assert generated.shape[1] == prompt.shape[1] + 5, "Generation length is incorrect"

    print("PASS: English, Tamil, and Tanglish tokenizer round-trip")
    print("PASS: Transformer forward pass and finite loss")
    print("PASS: autoregressive generation")
    print("JARVIS-LLM smoke test completed successfully (CPU).")


if __name__ == "__main__":
    main()
