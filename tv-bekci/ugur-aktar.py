"""TV'de bir defa çalıştırılır. Kaynağı ve eski servisi değiştirmez."""
from pathlib import Path
import getpass
import http.client
import json
import time
import urllib.parse

root = Path.home() / ".ugurbocegi"
config = json.loads((root / "config.json").read_text())
state = json.loads((root / "state.json").read_text())
data = {key: config[key] for key in ("basliklar", "hesap_uygulamalari", "evde", "aralik", "varsayilan_limit", "uyku")}
data["izlemeler"] = [x for x in state["izlemeler"] if x["son"] > time.time() - 604800]
payload = json.dumps(data, ensure_ascii=False).encode()
if len(payload) > 65536:
    raise SystemExit("Aktarım 64 KB sınırını aşıyor. Veri gönderilmedi.")

def post(path, body, headers):
    client = http.client.HTTPConnection("127.0.0.1", 8090, timeout=15)
    try:
        client.request("POST", path, body, headers)
        response = client.getresponse()
        response.read()
        if response.status not in (200, 303):
            raise SystemExit("İstek reddedildi. HTTP %d" % response.status)
        return response.getheader("Set-Cookie", "").split(";")[0]
    finally:
        client.close()

cookie = post("/giris", urllib.parse.urlencode({"pin": getpass.getpass("TV Bekçi PIN > ")}),
              {"Content-Type": "application/x-www-form-urlencoded"})
if not cookie.startswith("tvb="):
    raise SystemExit("Oturum açılamadı.")
post("/ugur/api/aktar", payload, {"Cookie": cookie, "X-TV": "1", "Content-Type": "application/json"})
print("Aktarılan başlık", len(data["basliklar"]), "izleme", len(data["izlemeler"]))
