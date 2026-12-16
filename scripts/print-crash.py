"""Prints the reason and the crashed thread of an Apple crash report (.ips)."""
import json
import sys

with open(sys.argv[1]) as report:
    report.readline()
    crash = json.load(report)

print("exception:", crash.get("exception"))
print("termination:", crash.get("termination"))
print("details:", crash.get("asi"))
images = crash["usedImages"]
for thread in crash["threads"]:
    if thread.get("triggered"):
        print("thread:", thread.get("name") or thread.get("queue"))
        for frame in thread["frames"][:40]:
            print("  ", images[frame["imageIndex"]].get("name"), frame.get("symbol", "?"))
