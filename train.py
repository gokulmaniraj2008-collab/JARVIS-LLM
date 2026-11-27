"""Train JARVIS-LLM from random weights on a UTF-8 text corpus."""
import os
import torch
from config import Config
from model import JARVISLLM
from tokenizer import ByteTokenizer


def main():
    cfg = Config()
    torch.manual_seed(cfg.seed)
    if not os.path.isfile(cfg.data_path):
        raise FileNotFoundError(f"Create {cfg.data_path} first; see data/README.md")
    text = open(cfg.data_path, "r", encoding="utf-8").read()
    tokenizer = ByteTokenizer()
    data = torch.tensor(tokenizer.encode(text), dtype=torch.long)
    if len(data) < cfg.block_size * 2:
        raise ValueError(f"Need at least {cfg.block_size * 2} UTF-8 bytes; found {len(data)}")
    split = int(0.9 * len(data))
    train_data, val_data = data[:split], data[split:]
    device = "cuda" if torch.cuda.is_available() else "cpu"
    model = JARVISLLM(cfg.vocab_size, cfg.block_size, cfg.n_embd, cfg.n_head, cfg.n_layer, cfg.dropout).to(device)
    optimizer = torch.optim.AdamW(model.parameters(), lr=cfg.learning_rate)

    def get_batch(source):
        starts = torch.randint(len(source) - cfg.block_size - 1, (cfg.batch_size,))
        x = torch.stack([source[i:i + cfg.block_size] for i in starts]).to(device)
        y = torch.stack([source[i + 1:i + cfg.block_size + 1] for i in starts]).to(device)
        return x, y

    os.makedirs(cfg.checkpoint_dir, exist_ok=True)
    print(f"Device: {device}; parameters: {sum(p.numel() for p in model.parameters()):,}; bytes: {len(data):,}")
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
            print(f"step {step:5d} | train loss {loss.item():.4f} | val loss {val_loss.item():.4f}")
            torch.save({"model": model.state_dict(), "config": cfg.__dict__}, os.path.join(cfg.checkpoint_dir, "latest.pt"))
    print("Training finished. Checkpoint: checkpoints/latest.pt")


if __name__ == "__main__":
    main()