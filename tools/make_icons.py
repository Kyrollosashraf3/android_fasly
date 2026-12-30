"""Rebuild the Android launcher icons from NEW_LOGO/LOGO.png.

Run from the repository root: python front_andriod/tools/make_icons.py
"""
import os
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
sys.path.insert(0, os.path.join(ROOT, 'tools'))

import make_icons  # noqa: E402,F401  (importing runs the full icon build)
