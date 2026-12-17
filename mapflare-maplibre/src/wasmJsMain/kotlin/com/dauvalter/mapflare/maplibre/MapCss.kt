package com.dauvalter.mapflare.maplibre

/**
 * What the map, its compass and its credits need to look right. MapLibre has a style sheet too, but every app
 * would have to add it to its page.
 */
internal const val MAP_CSS = """
.maplibregl-map { overflow: hidden; position: relative; font: 12px/20px system-ui, sans-serif; }
.maplibregl-canvas { position: absolute; left: 0; top: 0; }
.maplibregl-control-container { position: absolute; inset: 0; pointer-events: none; }
.maplibregl-ctrl-top-left, .maplibregl-ctrl-top-right,
.maplibregl-ctrl-bottom-left, .maplibregl-ctrl-bottom-right { position: absolute; z-index: 2; }
.maplibregl-ctrl-top-left { top: 0; left: 0; }
.maplibregl-ctrl-top-right { top: 0; right: 0; }
.maplibregl-ctrl-bottom-left { bottom: 0; left: 0; }
.maplibregl-ctrl-bottom-right { bottom: 0; right: 0; }
.maplibregl-ctrl { margin: 10px; }
.maplibregl-ctrl-group { background: #fff; border-radius: 50%; box-shadow: 0 1px 4px rgba(0, 0, 0, 0.3); }
.maplibregl-ctrl-group button { display: block; width: 36px; height: 36px; padding: 0; border: 0; background: none; }
.maplibregl-ctrl-compass .maplibregl-ctrl-icon { display: block; width: 100%; height: 100%;
  background: center no-repeat url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='24' height='24'%3E%3Cpath fill='%23e53935' d='M12 2l4 10H8z'/%3E%3Cpath fill='%23b0b6c3' d='M12 22l4-10H8z'/%3E%3C/svg%3E"); }
.maplibregl-ctrl-attrib { position: relative; background: rgba(255, 255, 255, 0.85); color: #222; border-radius: 12px;
  padding: 2px 8px; }
.maplibregl-ctrl-attrib.maplibregl-compact { min-width: 20px; min-height: 20px; padding: 2px; }
.maplibregl-ctrl-attrib.maplibregl-compact-show { padding: 2px 28px 2px 10px; }
.maplibregl-ctrl-attrib-button { display: none; }
.maplibregl-compact .maplibregl-ctrl-attrib-button { display: block; position: absolute; top: 0; right: 0;
  width: 24px; height: 24px; box-sizing: border-box; padding: 0; border: 0; list-style: none;
  background: center no-repeat url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='18' height='18'%3E%3Ccircle cx='9' cy='9' r='7.5' fill='none' stroke='%23444' stroke-width='1.5'/%3E%3Cpath fill='%23444' d='M8 8h2v5H8zM8 5h2v2H8z'/%3E%3C/svg%3E"); }
.maplibregl-ctrl-attrib-button::-webkit-details-marker { display: none; }
.maplibregl-compact .maplibregl-ctrl-attrib-inner { display: none; }
.maplibregl-compact-show .maplibregl-ctrl-attrib-inner { display: block; }
.maplibregl-ctrl-attrib a { color: inherit; text-decoration: none; }
"""
