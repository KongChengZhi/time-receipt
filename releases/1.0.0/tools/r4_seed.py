import base64, json, time
import xml.etree.ElementTree as ET
P = r'D:/Minimax工作区/time-receipt/shots/'
raw = base64.b64decode(open(P+'prefs.b64','rb').read())
root = ET.fromstring(raw)
now = int(time.time()*1000)
hourly = [0]*24
hourly[3] = 427
day = {
  "date": "20261206",
  "totalSeconds": 427,
  "perPackageSeconds": {"com.android.chrome": 427},
  "hourlySeconds": hourly,
  "receipts": [
    {"id": now-3600000, "timestamp": now-3600000, "pkg": "com.android.chrome", "appLabel": "Chrome",
     "minutes": 5, "dueUnits": 3, "note": "just one more video", "kind": "CREDIT", "trigger": "OPEN_APP"},
    {"id": now, "timestamp": now, "pkg": "com.android.chrome", "appLabel": "Chrome",
     "minutes": 5, "dueUnits": 3, "note": "\u5c31\u770b\u4e00\u773c just one more video", "kind": "CREDIT", "trigger": "OPEN_APP"}
  ],
  "refunds": 0
}
node = root.find(".//string[@name='day_20261206']")
if node is None:
    node = ET.SubElement(root, 'string')
    node.set('name', 'day_20261206')
node.text = json.dumps(day, ensure_ascii=False, separators=(',',':'))
out = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n" + ET.tostring(root, encoding='unicode')
open(P+'prefs-new.b64','w').write(base64.b64encode(out.encode('utf-8')).decode('ascii'))
print('seeded receipts', len(day['receipts']), 'now', now)
