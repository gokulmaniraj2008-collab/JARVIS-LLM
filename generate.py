"""Generate text using a locally trained JARVIS-LLM checkpoint."""
import argparse
import torch
from model import JARVISLLM
from tokenizer import ByteTokenizer


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--prompt", default="Vanakkam! How are you?")
    parser.add_argument("--max-new-tokens", type=int, default=200)
    parser.add_argument("--checkpoint", default="checkpoints/latest.pt")
    args = parser.parse_args()
    device = "cuda" if torch.cuda.is_available() else "cpu"
    checkpoint = torch.load(args.checkpoint, map_location=device)
    cfg = checkpoint["config"]
    model = JARVISLLM(cfg["vocab_size"], cfg["block_size"], cfg["n_embd"], cfg["n_head"], cfg["n_layer"], cfg["dropout"]).to(device)
    model.load_state_dict(checkpoint["model"])
    model.eval()
    tokenizer = ByteTokenizer()
    prompt = torch.tensor([tokenizer.encode(args.prompt)], dtype=torch.long, device=device)
    output = model.generate(prompt, max_new_tokens=args.max_new_tokens)
    print(tokenizer.decode(output[0].tolist()))


if __name__ == "__main__":
    main()