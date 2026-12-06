"""Uploads one version to Modrinth through its API.

For a build mc-publish cannot publish: mc-publish reads game versions with its own
parser, which does not know 26.x pre-releases such as 26.4-rc-1 and drops them, and
then refuses to upload with no game version left. Modrinth itself lists them.

    MODRINTH_TOKEN=... CHANGELOG=... python3 publish-modrinth.py \
        --project tDw1xQja --version 2.9.0+mc26.4-fabric --name "WebGUI 2.9.0 (26.4 Fabric, beta)" \
        --type beta --loader fabric --game-version 26.4-rc-1 --requires P7dR8mSH path/to/mod.jar
"""

import argparse
import json
import os
import sys
import urllib.error
import urllib.request
import uuid

API = "https://api.modrinth.com/v2/version"


def multipart(fields, files):
    boundary = uuid.uuid4().hex
    body = bytearray()
    for name, value in fields:
        body += f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"\r\n\r\n".encode()
        body += value.encode() + b"\r\n"
    for name, filename, data in files:
        body += (f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"; filename=\"{filename}\"\r\n"
                 "Content-Type: application/java-archive\r\n\r\n").encode()
        body += data + b"\r\n"
    body += f"--{boundary}--\r\n".encode()
    return f"multipart/form-data; boundary={boundary}", bytes(body)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--project", required=True)
    p.add_argument("--version", required=True)
    p.add_argument("--name", required=True)
    p.add_argument("--type", choices=["release", "beta", "alpha"], required=True)
    p.add_argument("--loader", action="append", required=True)
    p.add_argument("--game-version", action="append", required=True)
    p.add_argument("--requires", action="append", default=[], help="project id of a required dependency")
    p.add_argument("file")
    args = p.parse_args()

    token = os.environ.get("MODRINTH_TOKEN", "")
    if not token:
        sys.exit("MODRINTH_TOKEN is not set")
    with open(args.file, "rb") as f:
        jar = f.read()
    filename = os.path.basename(args.file)

    data = {
        "project_id": args.project,
        "name": args.name,
        "version_number": args.version,
        "changelog": os.environ.get("CHANGELOG", ""),
        "dependencies": [{"project_id": d, "dependency_type": "required"} for d in args.requires],
        "game_versions": args.game_version,
        "version_type": args.type,
        "loaders": args.loader,
        "featured": False,
        "status": "listed",
        "file_parts": ["file"],
        "primary_file": "file",
    }
    content_type, body = multipart([("data", json.dumps(data))], [("file", filename, jar)])
    request = urllib.request.Request(API, data=body, method="POST", headers={
        "Authorization": token,
        "Content-Type": content_type,
        "User-Agent": "mc-webgui/webgui release workflow",
    })
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            created = json.load(response)
    except urllib.error.HTTPError as e:
        sys.exit(f"Modrinth refused {args.version}: HTTP {e.code} {e.read().decode('utf-8', 'replace')}")
    print(f"Published {created.get('version_number')} ({created.get('id')}) with {filename}")


if __name__ == "__main__":
    main()
