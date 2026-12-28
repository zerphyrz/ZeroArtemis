"""Finds, pairs and streams from a real host with the app in an emulator, and loses the connection once."""
import base64
import json
import os
import re
import ssl
import subprocess
import sys
import time
import urllib.request

APP = 'com.zerphyrz.zeroartemis'
OUT = os.path.abspath('out')
os.makedirs(OUT, exist_ok=True)
failures = []


def sh(command, check=False):
    return subprocess.run(command, shell=True, check=check, capture_output=True, text=True, errors='replace').stdout


def adb(command):
    return sh('adb shell ' + "'" + command.replace("'", "'\\''") + "'")


def background(command, log):
    return subprocess.Popen(command, shell=True, stdout=open(f'{OUT}/{log}', 'w'), stderr=subprocess.STDOUT)


def shot(name):
    with open(f'{OUT}/{name}.png', 'wb') as f:
        f.write(subprocess.run('adb exec-out screencap -p', shell=True, capture_output=True).stdout)


def nodes():
    adb('rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml')
    found = []
    for tag in re.findall(r'<node [^>]*>', sh('adb exec-out cat /sdcard/ui.xml')):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', tag))
        x1, y1, x2, y2 = map(int, re.findall(r'\d+', a['bounds']))
        found.append((a['text'] or a['content-desc'], (x1 + x2) // 2, (y1 + y2) // 2))
    return found


def wait_text(pattern, seconds, required=True):
    end = time.time() + seconds
    while time.time() < end:
        for node in nodes():
            if re.search(pattern, node[0]):
                return node
        time.sleep(0.5)
    if required:
        shot('missing')
        fail(f'"{pattern}" did not appear. Visible: {[n[0] for n in nodes() if n[0]]}')
    return None


def tap(node):
    adb(f'input tap {node[1]} {node[2]}')


def log():
    return sh('adb logcat -d')


def wait_log(pattern, seconds, count=1):
    end = time.time() + seconds
    while time.time() < end:
        if len(re.findall(pattern, log())) >= count:
            return True
        time.sleep(1)
    return False


def finish():
    open(f'{OUT}/logcat.txt', 'w').write(log())
    print('\n'.join(line for line in log().splitlines() if re.search(r'com\.limelight\.LimeLog|LimeLog', line))[-6000:])
    if 'FATAL EXCEPTION' in log() and APP in log():
        failures.append('the app crashed')
    print('FAILED: ' + '; '.join(failures) if failures else 'PASSED')
    sys.exit(1 if failures else 0)


def fail(message):
    failures.append(message)
    finish()


def host(path, body):
    request = urllib.request.Request('https://localhost:47990/api/' + path, json.dumps(body).encode(), {
        'Authorization': 'Basic ' + base64.b64encode(b'test:test').decode(), 'Content-Type': 'application/json'})
    return urllib.request.urlopen(request, context=ssl._create_unverified_context(), timeout=20).read().decode()


def block(on):
    for rule in ('-p udp -m multiport --dports 47998:48010', '-p tcp -m multiport --dports 47984,47989,48010'):
        sh(f'sudo iptables -{"I" if on else "D"} INPUT -i lo {rule} -j DROP')


# The PC: a screen with moving content and a tone
os.environ['DISPLAY'] = ':9'
background('Xvfb :9 -screen 0 1280x720x24', 'xvfb.txt')
sh('pulseaudio --start --exit-idle-time=-1')
time.sleep(2)
background('openbox', 'openbox.txt')
background('ffplay -loglevel error -f lavfi -i "testsrc=size=1280x720:rate=60" -left 0 -top 0 -noborder', 'video.txt')
background('ffmpeg -loglevel error -re -f lavfi -i "sine=frequency=440:sample_rate=48000" -ac 2 -f pulse default', 'audio.txt')
sh('sunshine --creds test test')

sh(f'adb install -r apk/debug/*.apk')
adb('settings put secure immersive_mode_confirmations confirmed')
adb(f'cmd locale set-app-locales {APP} --locales in')
sh('adb logcat -G 16M; adb logcat -c')
adb(f'am start -n {APP}/com.limelight.PcView')
time.sleep(6)
shot('1-searching')

prefs = sh(f'adb shell run-as {APP} cat shared_prefs/{APP}_preferences.xml')
size = sorted(map(int, re.findall(r'\d+', adb('wm size').split(':')[-1])), reverse=True)
print('screen', size, 'chosen', re.findall(r'(?:list_resolution|list_fps|seekbar_bitrate_kbps)"[^/<]*', prefs))
if f'list_resolution">{size[0]}x{size[1]}' not in prefs and 'list_resolution">1920x' not in prefs:
    failures.append('the resolution does not fit the screen')

# Encoding and decoding without a GPU is too slow for the resolution of the tablet
adb(f'am force-stop {APP}')
sh(f'''adb shell "run-as {APP} sed -i -e 's/list_resolution\\">[^<]*/list_resolution\\">1280x720/' -e 's/seekbar_bitrate_kbps\\" value=\\"[0-9]*/seekbar_bitrate_kbps\\" value=\\"8000/' shared_prefs/{APP}_preferences.xml"''')
adb(f'am start -n {APP}/com.limelight.PcView')
time.sleep(4)

background('sunshine capture=x11 encoder=software min_log_level=info', 'host.txt')
started = time.time()
pc = wait_text('memasangkan', 60)
print(f'found the PC {time.time() - started:.1f} s after its start')
shot('2-found')
tap(pc)
pin = wait_text(r'\b\d{4}\b', 20)
shot('3-pin')
print('pairing', host('pin', {'pin': re.search(r'\b\d{4}\b', pin[0])[0], 'name': 'ci'}))
desktop = wait_text('Desktop', 30)
time.sleep(3)
shot('4-games')

adb('input keyevent BACK')
wait_text('Siap', 20)
shot('5-paired')
tap(wait_text('Opsi lain', 10))
wait_text('Hapus PC', 10)
shot('6-menu')
adb('input keyevent BACK')
tap(wait_text('Tambah PC', 10))
time.sleep(3)
shot('7-add')
adb('input keyevent BACK')
adb('input keyevent BACK')
if not wait_text('Pengaturan', 5, False):
    adb(f'am start -n {APP}/com.limelight.PcView')
tap(wait_text('Pengaturan', 10))
wait_text('Dasar|Video', 10)
time.sleep(2)
shot('8-settings')
gamepad = wait_text('^Gamepad$', 5)
tap(gamepad)
time.sleep(2)
shot('9-settings-gamepad')
adb('input keyevent BACK')

tap(wait_text('Siap', 20))
tap(wait_text('Desktop', 20))
if not wait_log('Audio track configuration', 40):
    fail('the stream did not start')
time.sleep(25)
shot('10-stream')
dry = re.findall(r'Audio ran dry, now buffering \d+ ms', log())
print('audio ran dry', len(dry), 'times in 25 s', dry[-1:])
adb('input keyevent BACK')
time.sleep(3)
shot('11-game-menu')
adb('input keyevent BACK')

block(True)
lost = wait_log('Reconnecting after a lost connection', 40)
shot('12-reconnecting')
time.sleep(6)
block(False)
if not lost:
    failures.append('the lost connection was not noticed')
elif not wait_log('Audio track configuration', 60, 2):
    failures.append('the app did not reconnect')
time.sleep(8)
shot('13-reconnected')
finish()
