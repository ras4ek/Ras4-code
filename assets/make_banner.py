#!/usr/bin/env python3
"""Write assets/banner.svg: Ras4.Code wordmark on a black AMOLED field."""

import pathlib

HERE = pathlib.Path(__file__).parent

SVG = """<svg xmlns="http://www.w3.org/2000/svg" width="900" height="260" viewBox="0 0 900 260">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0" stop-color="#0B0F14"/>
      <stop offset="1" stop-color="#000000"/>
    </linearGradient>
  </defs>
  <rect width="900" height="260" rx="28" fill="url(#bg)"/>
  <rect x="1" y="1" width="898" height="258" rx="27" fill="none" stroke="#1F2937" stroke-width="2"/>
  <rect x="65" y="34" width="184" height="184" rx="46" fill="#000000" stroke="#5EEAD4" stroke-opacity="0.45" stroke-width="2"/>
  <g transform="translate(157 126) scale(1.95) translate(-54 -54)" fill="none" stroke-linecap="round" stroke-linejoin="round">
    <path d="M41 34 L22 54 L41 74" stroke="#FFFFFF" stroke-width="6.5"/>
    <path d="M67 34 L86 54 L67 74" stroke="#FFFFFF" stroke-width="6.5"/>
    <path d="M62 29 L46 79" stroke="#5EEAD4" stroke-width="6.5"/>
  </g>
  <text x="285" y="146" font-family="Noto Sans, DejaVu Sans, Arial, sans-serif" font-weight="700" font-size="82" fill="#FFFFFF">Ras4.Code</text>
  <text x="288" y="196" font-family="Noto Sans, DejaVu Sans, Arial, sans-serif" font-size="29" fill="#5EEAD4">opencode on your phone</text>
</svg>
"""


def main():
    out = HERE / "banner.svg"
    out.write_text(SVG)
    print("wrote", out)


if __name__ == "__main__":
    main()
