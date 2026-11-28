"""Time-ordered UUIDs (version 7, RFC 9562).

Random UUID4 keys land all over the primary-key index, so with millions of rows every insert
touches a different page. UUID7 starts with the creation time in milliseconds, so new rows go to
the end of the index like an auto-increment number, while the id stays unguessable (74 random bits).
"""
import os
import time
import uuid


def uuid7() -> uuid.UUID:
    ms = time.time_ns() // 1_000_000
    rand = int.from_bytes(os.urandom(10), "big")  # 80 random bits, 74 of them used
    rand_a = rand >> 68  # 12 bits
    rand_b = rand & ((1 << 62) - 1)  # 62 bits
    value = ((ms & ((1 << 48) - 1)) << 80) | (0x7 << 76) | (rand_a << 64) | (0b10 << 62) | rand_b
    return uuid.UUID(int=value)
