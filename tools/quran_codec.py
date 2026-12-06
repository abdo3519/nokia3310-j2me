#!/usr/bin/env python3
"""Order-1 adaptive range coder for Quran text. Reference implementation.

This is the *proof* version of the codec that ships in core/src/ar/TextCodec.java:
same model, same bit stream, plain Python. Keeping both lets the build encode
here and verify on the host that the Java decoder reproduces the exact text, so
a subtle mismatch is caught before anything reaches the phone.

Model: order-1 adaptive frequencies over a small alphabet (Arabic letters, marks,
digits, space, and one end-of-ayah separator). Frequencies start at 1 and are
rescaled when a context gets too heavy, which is why no model header is stored
in the data at all -- the decoder rebuilds it as it reads.

Measured on Tanzil uthmani/simple: ~3.1 bits/char, i.e. ~265 KB per script for
~700k characters.
"""
import sys

TOP = 1 << 24
BOT = 1 << 16
MASK = 0xFFFFFFFF
MAX_TOTAL = 1 << 13
SEP = "\u0000"  # end-of-ayah marker, never appears in real text


class Model(object):
    """Adaptive order-1 frequencies: freq[prev][sym], prev = LAST for start."""

    def __init__(self, alphabet):
        self.alphabet = alphabet
        self.index = dict((ch, i) for i, ch in enumerate(alphabet))
        self.n = len(alphabet)
        self.last = self.n  # start-of-stream context
        self.freq = [[1] * self.n for _ in range(self.n + 1)]
        self.total = [self.n] * (self.n + 1)

    def range_of(self, sym):
        row = self.freq[self.last]
        total = self.total[self.last]
        cum = 0
        for i in range(self.n):
            if i == sym:
                return cum, row[i], total
            cum += row[i]
        raise KeyError("symbol %d" % sym)

    def symbol_at(self, value):
        row = self.freq[self.last]
        cum = 0
        for i in range(self.n):
            if value < cum + row[i]:
                return i, cum, row[i], self.total[self.last]
            cum += row[i]
        raise ValueError("value %d out of range" % value)

    def update(self, sym):
        self.freq[self.last][sym] += 1
        self.total[self.last] += 1
        if self.total[self.last] >= MAX_TOTAL:
            for c in range(self.n + 1):
                row = self.freq[c]
                for i in range(self.n):
                    row[i] = (row[i] + 1) >> 1
                self.total[c] = sum(row)
        self.last = sym


class Encoder(object):
    def __init__(self, out):
        self.out = out
        self.low = 0
        self.range = MASK
        self.pending = 0

    def encode(self, cum, freq, total):
        r = self.range // total
        self.low = (self.low + cum * r) & MASK
        self.range = r * freq
        self._normalise()

    def _normalise(self):
        while True:
            if (self.low ^ (self.low + self.range)) >= TOP:
                if self.range >= BOT:
                    break
                self.range = (-self.low) & (BOT - 1)
            self.out.append((self.low >> 24) & 0xFF)
            self.low = (self.low << 8) & MASK
            self.range = (self.range << 8) & MASK

    def flush(self):
        for _ in range(4):
            self.out.append((self.low >> 24) & 0xFF)
            self.low = (self.low << 8) & MASK


class Decoder(object):
    def __init__(self, data):
        self.data = data
        self.pos = 0
        self.low = 0
        self.range = MASK
        self.code = 0
        for _ in range(4):
            self.code = ((self.code << 8) | self._read()) & MASK

    def _read(self):
        if self.pos >= len(self.data):
            return 0
        value = self.data[self.pos]
        self.pos += 1
        return value

    def value(self, total):
        r = self.range // total
        return ((self.code - self.low) & MASK) // r if r else 0

    def consume(self, cum, freq, total):
        r = self.range // total
        self.low = (self.low + cum * r) & MASK
        self.range = r * freq
        while True:
            if (self.low ^ (self.low + self.range)) >= TOP:
                if self.range >= BOT:
                    break
                self.range = (-self.low) & (BOT - 1)
            self.code = ((self.code << 8) | self._read()) & MASK
            self.low = (self.low << 8) & MASK
            self.range = (self.range << 8) & MASK


def encode(text, alphabet):
    out = bytearray()
    encoder = Encoder(out)
    model = Model(alphabet)
    for ch in text:
        sym = model.index[ch]
        cum, freq, total = model.range_of(sym)
        encoder.encode(cum, freq, total)
        model.update(sym)
    encoder.flush()
    return bytes(out)


def decode(data, alphabet, length):
    decoder = Decoder(data)
    model = Model(alphabet)
    chars = []
    for _ in range(length):
        value = decoder.value(model.total[model.last])
        sym, cum, freq, total = model.symbol_at(value)
        decoder.consume(cum, freq, total)
        model.update(sym)
        chars.append(alphabet[sym])
    return "".join(chars)


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else None
    if path is None:
        sample = "\u0628\u0633\u0645 \u0627\u0644\u0644\u0647"
        alphabet = sorted(set(sample + SEP))
        blob = encode(sample, alphabet)
        back = decode(blob, alphabet, len(sample))
        print("bytes=%d ok=%s" % (len(blob), back == sample))
        return 0 if back == sample else 1

    text = open(path, encoding="utf-8").read()
    alphabet = sorted(set(text + SEP))
    blob = encode(text, alphabet)
    back = decode(blob, alphabet, len(text))
    print("%s: %d chars, alphabet %d, %d bytes (%.2f bits/char), roundtrip %s"
          % (path, len(text), len(alphabet), len(blob),
             len(blob) * 8.0 / len(text), "ok" if back == text else "MISMATCH"))
    return 0 if back == text else 1


if __name__ == "__main__":
    sys.exit(main())
