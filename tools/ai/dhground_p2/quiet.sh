#!/bin/bash
# waits until no other heavy java/python test (e.g. tools/ai/test_dh_ground.py and its Probe) has run for 20 s; prints the load
q=0; while [ $q -lt 4 ]; do if pgrep -f "test_dh_ground.py|dhground.Probe|test_.*\.py" >/dev/null; then q=0; else q=$((q+1)); fi; sleep 5; done; uptime
