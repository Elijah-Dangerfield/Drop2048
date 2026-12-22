#!/usr/bin/env python3
"""Replaces the App Store preview video and screenshots with the ones in docs/store/assets/ios.

  python3 -I scripts/upload_store_media.py            # says what it would replace
  python3 -I scripts/upload_store_media.py --upload   # replaces it

Releases never run this. It needs a version that is still editable, and it stops
if there isn't one. The header and search art is uploaded by hand, see
docs/store/listing.md.

Reads apple.ascKeyId, apple.ascIssuerId and apple.ascKeyPath from
~/.config/appsetup/credentials.properties. Needs the `cryptography` package.
"""
import base64
import hashlib
import json
import pathlib
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec, utils

API = "https://api.appstoreconnect.apple.com"
BUNDLE_ID = "com.dangerfield.drop2048.Drop2048"
LOCALE = "en-US"
# The slot for 6.9-inch iPhones. Smaller phones are shown the same files.
DEVICE = "IPHONE_67"
POSTER_TIME = "00:00:16:27"
EDITABLE = {"PREPARE_FOR_SUBMISSION", "DEVELOPER_REJECTED", "REJECTED", "METADATA_REJECTED", "INVALID_BINARY"}
ASSETS = pathlib.Path(__file__).resolve().parent.parent / "docs/store/assets/ios"
CREDENTIALS = pathlib.Path.home() / ".config/appsetup/credentials.properties"


def token():
    lines = (line.split("=", 1) for line in CREDENTIALS.read_text().splitlines() if "=" in line)
    keys = {name.strip(): value.strip() for name, value in lines}
    key = serialization.load_pem_private_key(
        pathlib.Path(keys["apple.ascKeyPath"]).expanduser().read_bytes(), None
    )
    now = int(time.time())
    claims = [
        {"alg": "ES256", "kid": keys["apple.ascKeyId"], "typ": "JWT"},
        {"iss": keys["apple.ascIssuerId"], "iat": now, "exp": now + 1100, "aud": "appstoreconnect-v1"},
    ]
    unsigned = b".".join(encode(json.dumps(part).encode()) for part in claims)
    r, s = utils.decode_dss_signature(key.sign(unsigned, ec.ECDSA(hashes.SHA256())))
    return (unsigned + b"." + encode(r.to_bytes(32, "big") + s.to_bytes(32, "big"))).decode()


def encode(raw):
    return base64.urlsafe_b64encode(raw).rstrip(b"=")


def call(method, path, body=None):
    request = urllib.request.Request(
        API + path,
        method=method,
        data=json.dumps(body).encode() if body else None,
        headers={"Authorization": "Bearer " + token(), "Content-Type": "application/json"},
    )
    try:
        raw = urllib.request.urlopen(request).read()
    except urllib.error.HTTPError as error:
        sys.exit(f"{method} {path}: HTTP {error.code} {error.read().decode()[:1500]}")
    return json.loads(raw)["data"] if raw else None


def resource(kind, attributes, parent, parent_kind, parent_id):
    return {
        "data": {
            "type": kind,
            "attributes": attributes,
            "relationships": {parent: {"data": {"type": parent_kind, "id": parent_id}}},
        }
    }


def editable_localization():
    query = urllib.parse.urlencode({"filter[bundleId]": BUNDLE_ID})
    app = call("GET", f"/v1/apps?{query}")[0]["id"]
    versions = call("GET", f"/v1/apps/{app}/appStoreVersions?limit=5")
    version = next((v for v in versions if v["attributes"]["appStoreState"] in EDITABLE), None)
    if version is None:
        sys.exit("No editable version. Create the next version in App Store Connect first.")
    print("Version", version["attributes"]["versionString"], version["attributes"]["appStoreState"])
    languages = call("GET", f"/v1/appStoreVersions/{version['id']}/appStoreVersionLocalizations")
    return next(item["id"] for item in languages if item["attributes"]["locale"] == LOCALE)


def replace(localization, files, collection, item, type_field, device, extra, upload):
    """[collection] and [item] are Apple's names, such as appScreenshotSets and appScreenshots."""
    sets = call("GET", f"/v1/appStoreVersionLocalizations/{localization}/{collection}")
    current = next((s for s in sets if s["attributes"][type_field] == device), None)
    old = call("GET", f"/v1/{collection}/{current['id']}/{item}") if current else []
    print(f"{item}: {len(old)} there now, {len(files)} to upload")
    for file in files:
        print("  ", file.name)
    if not upload:
        return
    if current is None:
        current = call("POST", f"/v1/{collection}", resource(
            collection, {type_field: device},
            "appStoreVersionLocalization", "appStoreVersionLocalizations", localization,
        ))
    for entry in old:
        call("DELETE", f"/v1/{item}/{entry['id']}")
    for file in files:
        send(file, item, collection, current["id"], extra)


def drop_other_sizes(localization, upload):
    """A leftover set wins over the 6.9-inch one on its own devices, so old art would stay up there."""
    for entry in call("GET", f"/v1/appStoreVersionLocalizations/{localization}/appScreenshotSets"):
        device = entry["attributes"]["screenshotDisplayType"]
        if device == f"APP_{DEVICE}":
            continue
        print("Old set to remove:", device)
        if upload:
            call("DELETE", f"/v1/appScreenshotSets/{entry['id']}")


def send(file, item, collection, set_id, extra):
    data = file.read_bytes()
    reserved = call("POST", f"/v1/{item}", resource(
        item, {"fileName": file.name, "fileSize": len(data), **extra},
        collection.removesuffix("s"), collection, set_id,
    ))
    for part in reserved["attributes"]["uploadOperations"]:
        chunk = data[part["offset"]:part["offset"] + part["length"]]
        headers = {header["name"]: header["value"] for header in part["requestHeaders"]}
        urllib.request.urlopen(
            urllib.request.Request(part["url"], data=chunk, method=part["method"], headers=headers)
        )
    done = {"uploaded": True, "sourceFileChecksum": hashlib.md5(data).hexdigest()}
    call("PATCH", f"/v1/{item}/{reserved['id']}", {
        "data": {"type": item, "id": reserved["id"], "attributes": done}
    })
    print("   uploaded", file.name)


def main():
    upload = "--upload" in sys.argv[1:]
    screenshots = sorted((ASSETS / "screenshots").glob("*.png"))
    previews = sorted((ASSETS / "preview").glob("*.mp4"))
    if not screenshots or len(previews) != 1:
        sys.exit(f"Expected screenshots and one preview in {ASSETS}")
    localization = editable_localization()
    replace(localization, screenshots, "appScreenshotSets", "appScreenshots",
            "screenshotDisplayType", f"APP_{DEVICE}", {}, upload)
    replace(localization, previews, "appPreviewSets", "appPreviews",
            "previewType", DEVICE, {"mimeType": "video/mp4", "previewFrameTimeCode": POSTER_TIME}, upload)
    drop_other_sizes(localization, upload)
    if not upload:
        print("Nothing changed. Run again with --upload to replace them.")


if __name__ == "__main__":
    main()
