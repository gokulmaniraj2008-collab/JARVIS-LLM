"""UTF-8 byte tokenizer: supports English, Tamil and Tanglish without pretrained assets."""


class ByteTokenizer:
    vocab_size = 256

    def encode(self, text: str) -> list[int]:
        return list(text.encode("utf-8"))

    def decode(self, token_ids: list[int]) -> str:
        raw = bytes(max(0, min(255, int(i))) for i in token_ids)
        return raw.decode("utf-8", errors="replace")
