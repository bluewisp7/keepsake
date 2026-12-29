#!/usr/bin/env python3
"""Decrypts a copy of Keepsake's encrypted folder on a computer, without the app.

    python3 decrypt-folder.py path/to/.keepsake-encrypted path/to/output

Asks for the password, or for the recovery key with --recovery-key. The encrypted folder is only
read. The output holds ordinary, readable files: keep it somewhere safe. Existing files are never
overwritten.

Needs Python 3.9 or newer and the "cryptography" package (pip install cryptography). The formats
are described in app/src/main/java/app/keepsake/gallery/data/encrypted: EncryptedKeyFile,
EncryptedFileFormat and EncryptedItemMetadata.

If vault.key is gone, pass a saved copy with --key-file.
"""
import argparse
import getpass
import hashlib
import json
import os
import struct
import sys
import unicodedata
from pathlib import Path

try:
    from cryptography.exceptions import InvalidTag
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
except ImportError:
    sys.exit('The "cryptography" package is missing. Install it with: pip install cryptography')

TAG = 16
KEY_MAGIC, KEY_PREFIX, SLOT_FIELDS, SLOT = b"KSENCKEY", 8 + 1 + 16, 1 + 4 + 16, 1 + 4 + 16 + 12 + 32 + TAG
FILE_MAGIC, FILE_FIELDS = b"KSENCFIL", 8 + 1 + 1 + 16 + 4 + 8
FILE_HEADER = FILE_FIELDS + 12 + 32 + TAG
MEDIA, METADATA = 1, 2
METADATA_FORMAT = 1


class Refused(Exception):
    """The message is safe to show: it never holds a key or a password."""


def open_master_key(data: bytes, secret: str, slot: int) -> bytes:
    if data[:8] != KEY_MAGIC or len(data) != KEY_PREFIX + 2 * SLOT:
        raise Refused("This is not a Keepsake key file, or it is damaged.")
    if data[8] != 1:
        raise Refused("The key file was made by a newer version of Keepsake.")
    start = KEY_PREFIX + (slot - 1) * SLOT
    fields = data[start:start + SLOT_FIELDS]
    stored_slot, iterations, salt = struct.unpack(">BI16s", fields)
    if stored_slot != slot or not 100_000 <= iterations <= 10_000_000:
        raise Refused("The key file is damaged.")
    nonce = data[start + SLOT_FIELDS:start + SLOT_FIELDS + 12]
    sealed = data[start + SLOT_FIELDS + 12:start + SLOT]
    hex_secret = secret.encode("utf-8").hex().encode("ascii")
    key = hashlib.pbkdf2_hmac("sha256", hex_secret, salt, iterations, 32)
    try:
        return AESGCM(key).decrypt(nonce, sealed, data[:KEY_PREFIX] + fields)
    except InvalidTag:
        raise Refused("Wrong password or recovery key, or the key file is damaged.") from None


def decrypt_chunks(path: Path, master_key: bytes, kind: int):
    """Yields the plain content of one file; every chunk is checked before it is handed out."""
    actual_size = path.stat().st_size
    with path.open("rb") as source:
        header = source.read(FILE_HEADER)
        if len(header) != FILE_HEADER or header[:8] != FILE_MAGIC:
            raise Refused("not an encrypted Keepsake file")
        if header[8] != 1:
            raise Refused("made by a newer version of Keepsake")
        fields = header[:FILE_FIELDS]
        stored_kind, _, chunk_size, plain_size = struct.unpack(">B16sIQ", fields[9:])
        nonce = header[FILE_FIELDS:FILE_FIELDS + 12]
        try:
            cipher = AESGCM(AESGCM(master_key).decrypt(nonce, header[FILE_FIELDS + 12:], fields))
            chunks = (plain_size + chunk_size - 1) // chunk_size
            if stored_kind != kind or actual_size != FILE_HEADER + plain_size + chunks * TAG:
                raise Refused("damaged or incomplete")
            for index in range(chunks):
                yield cipher.decrypt(struct.pack(">IQ", 0, index), source.read(chunk_size + TAG), None)
        except InvalidTag:
            raise Refused("damaged, or encrypted with another key") from None


def is_safe_name(name) -> bool:
    return (isinstance(name, str) and name.strip() != "" and name not in (".", "..")
            and not any(c in "/\\" or unicodedata.category(c) == "Cc" for c in name))


def read_metadata(path: Path, master_key: bytes) -> dict:
    item = json.loads(b"".join(decrypt_chunks(path, master_key, METADATA)))
    if item.get("format") != METADATA_FORMAT:
        raise Refused("made by a newer version of Keepsake")
    folders = item["folder"].split("/") if item["folder"] else []
    # the names become a path here, so nothing may lead out of the output folder
    if not all(map(is_safe_name, folders + [item["name"]])):
        raise Refused("it has an unsafe name")
    return item


def free_name(folder: Path, name: str) -> Path:
    stem, extension = os.path.splitext(name)
    candidate, number = folder / name, 1
    while candidate.exists():
        candidate, number = folder / f"{stem} ({number}){extension}", number + 1
    return candidate


def extract(meta_path: Path, master_key: bytes, output: Path) -> None:
    item = read_metadata(meta_path, master_key)
    folder = output.joinpath(*item["folder"].split("/")) if item["folder"] else output
    folder.mkdir(parents=True, exist_ok=True)
    partial = folder / f".{meta_path.stem}.part"
    digest = hashlib.sha256()
    try:
        with partial.open("wb") as target:
            for chunk in decrypt_chunks(meta_path.with_suffix(".data"), master_key, MEDIA):
                digest.update(chunk)
                target.write(chunk)
        if digest.hexdigest() != item["sha256"]:
            raise Refused("its content does not match its checksum")
        seconds = item["modifiedTime"] / 1000
        os.utime(partial, (seconds, seconds))
        partial.rename(free_name(folder, item["name"]))
    finally:
        partial.unlink(missing_ok=True)


def main() -> None:
    parser = argparse.ArgumentParser(description="Decrypts a copy of Keepsake's encrypted folder.")
    parser.add_argument("encrypted", type=Path, help="the .keepsake-encrypted folder")
    parser.add_argument("output", type=Path, help="where the readable files go")
    parser.add_argument("--key-file", type=Path, help="a saved copy of vault.key")
    parser.add_argument("--recovery-key", action="store_true", help="ask for the recovery key instead of the password")
    options = parser.parse_args()

    try:
        key_data = (options.key_file or options.encrypted / "vault.key").read_bytes()
        if options.recovery_key:
            typed = getpass.getpass("Recovery key: ")
            secret, slot = "".join(c for c in typed.upper() if c.isalnum()), 2
        else:
            secret, slot = unicodedata.normalize("NFC", getpass.getpass("Password: ")), 1
        master_key = open_master_key(key_data, secret, slot)
    except OSError as error:
        sys.exit(f"The key file can't be read: {error.strerror}")
    except Refused as error:
        sys.exit(str(error))

    options.output.mkdir(parents=True, exist_ok=True)
    done, failed = 0, []
    for meta_path in sorted(options.encrypted.glob("*.meta")):
        try:
            extract(meta_path, master_key, options.output)
            done += 1
            print(f"\r{done} files", end="", flush=True)
        except (Refused, OSError, KeyError, TypeError, AttributeError, ValueError) as error:
            reason = str(error) if isinstance(error, Refused) else "it can't be read or written"
            failed.append(f"{meta_path.stem}: {reason}")
    print(f"\r{done} files decrypted, {len(failed)} failed")
    for line in failed:
        print("  " + line)
    if failed:
        sys.exit(1)


if __name__ == "__main__":
    main()
