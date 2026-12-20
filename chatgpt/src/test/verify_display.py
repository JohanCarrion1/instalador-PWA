import re
import subprocess
import time
import xml.etree.ElementTree as ET


PACKAGE = "com.johancarrion.chatgptweb"
ACTIVITY = f"{PACKAGE}/.ChatGptActivity"
DUMP = "/sdcard/chatgpt-display.xml"


def adb(*args):
    return subprocess.run(["adb", *args], check=True, capture_output=True, text=True, timeout=40).stdout


def wait_for_ui_text(label):
    for _ in range(6):
        if "dumped to:" in adb("shell", "uiautomator", "dump", DUMP):
            hierarchy = ET.fromstring(adb("exec-out", "cat", DUMP))
            for node in hierarchy.iter("node"):
                if node.get("text") == label:
                    return node
        time.sleep(1)
    raise AssertionError(f"No apareció en pantalla: {label}")


def tap(label):
    node = wait_for_ui_text(label)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def start():
    output = adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    assert "Status: ok" in output, output
    wait_for_ui_text("Iniciar sesión")


def wait_for_preferences(desktop):
    for _ in range(6):
        try:
            preferences = ET.fromstring(adb("exec-out", "run-as", PACKAGE, "cat", "shared_prefs/display.xml"))
            zoom = preferences.find("./int[@name='zoom']")
            mode = preferences.find("./boolean[@name='desktop']")
            if zoom is not None and mode is not None:
                if zoom.get("value") == "90" and mode.get("value") == desktop:
                    return
        except (subprocess.CalledProcessError, ET.ParseError):
            pass
        time.sleep(1)
    raise AssertionError(f"No se guardó el zoom al 90 % con el modo escritorio en {desktop}.")


start()
tap("Opciones")
tap("Zoom (85 %)")
tap("90 %")
tap("Opciones")
wait_for_ui_text("Zoom (90 %)")
tap("Modo escritorio")
wait_for_preferences("true")

adb("shell", "am", "force-stop", PACKAGE)
start()
tap("Opciones")
wait_for_ui_text("Zoom (90 %)")
tap("Modo escritorio")
wait_for_preferences("false")
print("Zoom inicial de 85 %, zoom de 90 % persistente y modo escritorio conmutable verificados.")
