#!/usr/bin/env python3
"""Sends keys and mouse input to a Minecraft client on a separate X display and takes its F2 screenshots.

usage: client_input.py --display :77 --game-dir DIR --out DIR ACTION...
  focus | blur | key:NAME | down:NAME | up:NAME | click:N | mdown:N | mup:N | move:DX,DY | abs:X,Y | sleep:S | shot:NAME
NAME is an X keysym (r, Control_L, Escape). Buttons: 1 left, 3 right, 4/5 wheel up/down, 8/9 side buttons.
Never point it at your own desktop's display.
"""
import argparse
import ctypes
import pathlib
import time

parser = argparse.ArgumentParser(usage=__doc__)
parser.add_argument("--display", required=True)
parser.add_argument("--game-dir", type=pathlib.Path, required=True)
parser.add_argument("--out", type=pathlib.Path, required=True)
parser.add_argument("actions", nargs="+")
args = parser.parse_args()

x11 = ctypes.CDLL("libX11.so.6")
xtst = ctypes.CDLL("libXtst.so.6")
x11.XOpenDisplay.restype = ctypes.c_void_p
x11.XStringToKeysym.restype = ctypes.c_ulong
x11.XDefaultRootWindow.restype = ctypes.c_ulong
display = ctypes.c_void_p(x11.XOpenDisplay(args.display.encode()))
if not display:
    raise SystemExit(f"cannot open display {args.display}")


def top_window():
    root, parent, count = ctypes.c_ulong(), ctypes.c_ulong(), ctypes.c_uint()
    children = ctypes.POINTER(ctypes.c_ulong)()
    x11.XQueryTree(display, ctypes.c_ulong(x11.XDefaultRootWindow(display)), ctypes.byref(root), ctypes.byref(parent),
                   ctypes.byref(children), ctypes.byref(count))
    if not count.value:
        raise SystemExit("no window on the display")
    return children[count.value - 1]


def key(name, press):
    code = x11.XKeysymToKeycode(display, ctypes.c_ulong(x11.XStringToKeysym(name.encode())))
    xtst.XTestFakeKeyEvent(display, code, int(press), 0)
    x11.XFlush(display)


def button(number, press):
    xtst.XTestFakeButtonEvent(display, int(number), int(press), 0)
    x11.XFlush(display)


def shot(name):
    """Grabbing the X window shows old frames, so the game takes the picture."""
    folder = args.game_dir / "screenshots"
    before = set(folder.glob("*.png"))
    key("F2", True)
    time.sleep(0.06)
    key("F2", False)
    for _ in range(60):
        new = set(folder.glob("*.png")) - before
        if new:
            time.sleep(0.25)
            new.pop().replace(args.out / f"{name}.png")
            return
        time.sleep(0.05)
    raise SystemExit(f"no screenshot for {name}")


for action in args.actions:
    op, _, value = action.partition(":")
    if op in ("key", "down", "up", "click", "mdown", "mup"):
        send = key if op in ("key", "down", "up") else button
        if op not in ("up", "mup"):
            send(value, True)
        if op in ("key", "click"):
            time.sleep(0.08)
        if op not in ("down", "mdown"):
            send(value, False)
    elif op in ("move", "abs"):
        x, y = map(int, value.split(","))
        if op == "move":
            xtst.XTestFakeRelativeMotionEvent(display, x, y, 0)
        else:
            xtst.XTestFakeMotionEvent(display, -1, x, y, 0)
    elif op == "sleep":
        time.sleep(float(value))
    elif op in ("focus", "blur"):
        x11.XSetInputFocus(display, ctypes.c_ulong(top_window() if op == "focus" else 0), 1, 0)
    elif op == "shot":
        shot(value)
    else:
        raise SystemExit(f"unknown action {action}")
    x11.XFlush(display)
    time.sleep(0.05)
