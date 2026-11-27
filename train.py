"""Train JARVIS-LLM from random weights on a UTF-8 text corpus."""
import argparse
import os

import torch

from config import Config
from model import JARVISLLM
from tokenizer import ByteTokenizer


def load_bytes(path, tokenizer):
    if not os.path.isfile(path):
        raise FileNotFoundError(f"Missing {path}")
    with open(path, "r", encoding="utf-8") as handle:
        return torch.tensor(tokenizer.encode(handle.read()), dtype=torch.long)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", default=None, help="Training corpus (defaults to config.data_path)")
    parser.add_argument("--validation", default=None, help="Optional separate validation corpus")
    args = parser.parse_args()

    cfg = Config()
    torch.manual_seed(cfg.seed)
    tokenizer = ByteTokenizer()
    data_path = args.data or cfg.data_path
    data = load_bytes(data_path, tokenizer)

    if args.validation:
        train_data = data
        val_data = load_bytes(args.validation, tokenizer)
    else:
        split = int(0.9 * len(data))
        train_data, val_data = data[:split], data[split:]

    minimum = cfg.block_size + 1
    for label, source in (("training", train_data), ("validation", val_data)):
        if len(source) < minimum:
            raise ValueError(
                f"{label} corpus needs at least {minimum} UTF-8 bytes; found {len(source)}. "
                "Add more text or reduce block_size."
            )

    device = "cuda" if torch.cuda.is_available() else "cpu"
    model = JARVISLLM(
        cfg.vocab_size, cfg.block_size, cfg.n_embd, cfg.n_head,
        cfg.n_layer, cfg.dropout
    ).to(device)
    optimizer = torch.optim.AdamW(model.parameters(), lr=cfg.learning_rate)

    def get_batch(source):
        starts = torch.randint(len(source) - cfg.block_size, (cfg.batch_size,))
        x = torch.stack([source[i:i + cfg.block_size] for i in starts]).to(device)
        y = torch.stack([source[i + 1:i + cfg.block_size + 1] for i in starts]).to(device)
        return x, y

    os.makedirs(cfg.checkpoint_dir, exist_ok=True)
    parameter_count = sum(parameter.numel() for parameter in model.parameters())
    print(
        f"Device: {device}; parameters: {parameter_count:,}; "
        f"train bytes: {len(train_data):,}; validation bytes: {len(val_data):,}"
    )
    for step in range(1, cfg.max_steps + 1):
        model.train()
        x, y = get_batch(train_data)
        _, loss = model(x, y)
        optimizer.zero_grad(set_to_none=True)
        loss.backward()
        torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
        optimizer.step()

        if step % cfg.eval_interval == 0 or step == 1:
            model.eval()
            with torch.no_grad():
                vx, vy = get_batch(val_data)
                _, val_loss = model(vx, vy)
            print(
                f"step {step:5d} | train loss {loss.item():.4f} | "
                f"val loss {val_loss.item():.4f}"
            )
            torch.save(
                {"model": model.state_dict(), "config": cfg.__dict__},
                os.path.join(cfg.checkpoint_dir, "latest.pt"),
            )

    print(f"Training finished. Checkpoint: {cfg.checkpoint_dir}/latest.pt")


if __name__ == "__main__":
    main()
