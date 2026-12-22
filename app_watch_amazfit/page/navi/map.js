// Drawing the map on the watch. The phone sends roads and the route in metres east and north of an
// anchor; here they are turned so the way the traveller faces is up, and scaled to the screen.

const DEG = Math.PI / 180

// The colours of the phone's map: land, parks and water, and for streets, main roads and highways
// the fill and the darker outline round it.
export const COLORS = {
  bg: 0xe9e6df,
  area: [0xc3e4b5, 0x8fc6f0],
  fill: [0xffffff, 0xffd54f, 0xffa238],
  casing: [0xa9afb8, 0xc9a02a, 0xc9731a],
  routeEdge: 0x1a4fb8,
  route: 0x4285f4,
  me: 0x2f6bff
}
// Line widths in pixels of the casing and of the fill laid over it.
const CASING = [8, 13, 18]
const FILL = [5, 9, 13]

/** Pixels per metre: closer in when slow, further out when fast, so the next turn is always in view. */
export function scaleFor(kmh) {
  const s = 2.0 - (Math.min(Math.max(kmh, 10), 80) - 10) * (1.3 / 70)
  return s
}

export class MapView {
  constructor(canvas, w, h, cx, cy) {
    this.canvas = canvas
    this.w = w
    this.h = h
    this.cx = cx
    this.cy = cy
    this.map = { roads: [], route: [], areas: [] }
  }

  setMap(map) {
    this.map = { roads: map.roads || [], route: map.route || [], areas: map.areas || [] }
  }

  /** @param {{x:number,y:number}} pos metres from the anchor @param {number} heading degrees from north */
  draw(pos, heading, scale) {
    const { canvas, w, h, cx, cy } = this
    const sin = Math.sin(heading * DEG)
    const cos = Math.cos(heading * DEG)
    const pad = 40
    const project = (e, n) => {
      const dx = e - pos.x
      const dy = n - pos.y
      return [cx + (dx * cos - dy * sin) * scale, cy - (dx * sin + dy * cos) * scale]
    }
    const visible = (x, y) => x > -pad && x < w + pad && y > -pad && y < h + pad
    // The width of a line is part of the brush, set with setPaint, not of drawLine. [round] puts a dot at
    // each corner so that wide lines join without gaps.
    const line = (pts, color, width, round) => {
      canvas.setPaint({ color, line_width: width })
      let [px, py] = project(pts[0], pts[1])
      for (let i = 2; i < pts.length; i += 2) {
        const [x, y] = project(pts[i], pts[i + 1])
        // A long road can cross the screen with both ends outside it, so test the box of the segment.
        if (Math.max(x, px) > -pad && Math.min(x, px) < w + pad && Math.max(y, py) > -pad && Math.min(y, py) < h + pad) {
          canvas.drawLine({ x1: Math.round(px), y1: Math.round(py), x2: Math.round(x), y2: Math.round(y), color })
          if (round && visible(x, y)) {
            canvas.drawCircle({ center_x: Math.round(x), center_y: Math.round(y), radius: width / 2, color })
          }
        }
        px = x
        py = y
      }
    }

    canvas.clear({ x: 0, y: 0, w, h })

    // Parks and water under everything else.
    const areas = this.map.areas
    for (let i = 0; i < areas.length; i++) {
      const ring = areas[i]
      const data = []
      let minX = 1e9
      let maxX = -1e9
      let minY = 1e9
      let maxY = -1e9
      for (let j = 1; j + 1 < ring.length; j += 2) {
        const [x, y] = project(ring[j], ring[j + 1])
        data.push({ x: Math.round(x), y: Math.round(y) })
        if (x < minX) minX = x
        if (x > maxX) maxX = x
        if (y < minY) minY = y
        if (y > maxY) maxY = y
      }
      if (data.length < 3 || maxX < 0 || minX > w || maxY < 0 || minY > h) continue
      canvas.drawPoly({ data_array: data, color: COLORS.area[ring[0]] })
    }

    // Casings of all roads first, then the fills, so that crossings join up as on the phone's map.
    const roads = this.map.roads
    for (let pass = 0; pass < 2; pass++) {
      for (let tier = 0; tier <= 2; tier++) {
        const color = pass === 0 ? COLORS.casing[tier] : COLORS.fill[tier]
        const width = pass === 0 ? CASING[tier] : FILL[tier]
        for (let i = 0; i < roads.length; i++) {
          if (roads[i][0] === tier) line(roads[i].slice(1), color, width, tier > 0)
        }
      }
    }
    this.map.route.forEach((run) => line(run, COLORS.routeEdge, 20, true))
    this.map.route.forEach((run) => line(run, COLORS.route, 14, true))

    // The traveller: a dot with a point showing the heading, which is always up.
    canvas.drawCircle({ center_x: cx, center_y: cy, radius: 20, color: 0xffffff })
    canvas.drawCircle({ center_x: cx, center_y: cy, radius: 15, color: COLORS.me })
    canvas.setPaint({ color: 0xffffff, line_width: 4 })
    canvas.drawLine({ x1: cx, y1: cy - 8, x2: cx - 7, y2: cy + 6, color: 0xffffff })
    canvas.drawLine({ x1: cx, y1: cy - 8, x2: cx + 7, y2: cy + 6, color: 0xffffff })
  }
}

// How far each kind of turn bends from straight ahead, clockwise, in degrees.
const TURN_ANGLE = {
  depart: 0,
  straight: 0,
  slight_right: 40,
  right: 90,
  sharp_right: 140,
  slight_left: -40,
  left: -90,
  sharp_left: -140,
  uturn: 180,
  roundabout: 90,
  arrive: 0
}

/** The arrow of a turn, drawn into a square canvas of [size] pixels. */
export function drawTurn(canvas, size, turn, color = 0xffffff) {
  canvas.clear({ x: 0, y: 0, w: size, h: size })
  const u = size / 80
  const lw = Math.max(6, Math.round(9 * u))
  canvas.setPaint({ color, line_width: lw })
  const L = (x1, y1, x2, y2) => {
    canvas.drawLine({ x1: Math.round(x1 * u), y1: Math.round(y1 * u), x2: Math.round(x2 * u), y2: Math.round(y2 * u), color })
    canvas.drawCircle({ center_x: Math.round(x2 * u), center_y: Math.round(y2 * u), radius: lw / 2, color })
  }

  if (turn === 'arrive') {
    canvas.drawCircle({ center_x: 40 * u, center_y: 32 * u, radius: 20 * u, color })
    canvas.drawCircle({ center_x: 40 * u, center_y: 32 * u, radius: 9 * u, color: 0x101418 })
    L(40, 52, 40, 74)
    return
  }
  const angle = (TURN_ANGLE[turn] === undefined ? 0 : TURN_ANGLE[turn]) * DEG
  const bendX = 40
  const bendY = 44
  L(40, 74, bendX, bendY)
  // Straight on is the shaft alone, so it is made longer.
  const len = turn === 'straight' || turn === 'depart' ? 38 : 28
  let ex
  let ey
  if (turn === 'uturn') {
    // Up, over and back down.
    L(bendX, bendY, bendX, 14)
    L(bendX, 14, bendX - 24, 14)
    ex = bendX - 24
    ey = 34
    L(ex, 14, ex, ey)
    return arrowHead(canvas, u, lw, color, ex, ey, 180 * DEG)
  }
  ex = bendX + Math.sin(angle) * len
  ey = bendY - Math.cos(angle) * len
  L(bendX, bendY, ex, ey)
  arrowHead(canvas, u, lw, color, ex, ey, angle)
}

function arrowHead(canvas, u, lw, color, x, y, angle) {
  const size = 15
  canvas.setPaint({ color, line_width: lw })
  for (const side of [-1, 1]) {
    const a = angle + Math.PI + side * 0.75
    canvas.drawLine({
      x1: Math.round(x * u),
      y1: Math.round(y * u),
      x2: Math.round((x + Math.sin(a) * size) * u),
      y2: Math.round((y - Math.cos(a) * size) * u),
      color
    })
    canvas.drawCircle({
      center_x: Math.round((x + Math.sin(a) * size) * u),
      center_y: Math.round((y - Math.cos(a) * size) * u),
      radius: lw / 2,
      color
    })
  }
}
