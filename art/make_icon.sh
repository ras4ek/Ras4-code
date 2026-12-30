#!/bin/sh
# Ras4.Code's icon as a PNG for the readme and the store, the same shapes as
# res/drawable/ic_launcher_foreground.xml. Needs rsvg-convert.
here=$(cd "$(dirname "$0")" && pwd)
cat > "$here/icon.svg" <<'SVG'
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="1024" height="1024">
  <defs><clipPath id="r"><rect width="108" height="108" rx="24"/></clipPath></defs>
  <g clip-path="url(#r)">
    <rect width="108" height="108" fill="#000000"/>
    <g transform="translate(54 54) scale(0.86) translate(-54 -54)" fill="none" stroke-linecap="round" stroke-linejoin="round">
      <path d="M41 34 L22 54 L41 74" stroke="#FFFFFF" stroke-width="6.5"/>
      <path d="M67 34 L86 54 L67 74" stroke="#FFFFFF" stroke-width="6.5"/>
      <path d="M62 29 L46 79" stroke="#5EEAD4" stroke-width="6.5"/>
    </g>
  </g>
</svg>
SVG
rsvg-convert "$here/icon.svg" -o "$here/ras4code-1024.png"
