"""Starter configuration for a tiny from-scratch JARVIS-LLM."""

from dataclasses import dataclass


@dataclass
class Config:
    vocab_size: int = 256  # UTF-8 byte values
    block_size: int = 128
    batch_size: int = 16
    max_steps: int = 2000
    eval_interval: int = 200
    learning_rate: float = 3e-4
    n_embd: int = 128
    n_head: int = 4
    n_layer: int = 4
    dropout: float = 0.1
    seed: int = 42
    data_path: str = "data/train.txt"
    checkpoint_dir: str = "checkpoints"

