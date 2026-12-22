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
    this.map = { roads: [], route: [], areas: [], names: [] }
  }

  setMap(map) {
    this.map = { roads: map.roads || [], route: map.route || [], areas: map.areas || [], names: map.names || [] }
  }

  /** @param {{x:number,y:number}} pos metres from the anchor @param {number} heading degrees from north */
  draw(pos, heading, scale, me) {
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

    this.drawNames(project, scale)

    if (me) {
      // Browsing: the phone's own position wherever it falls on the map, if it is on screen.
      const [mx, my] = project(me.x, me.y)
      if (visible(mx, my)) {
        canvas.drawCircle({ center_x: Math.round(mx), center_y: Math.round(my), radius: 16, color: 0xffffff })
        canvas.drawCircle({ center_x: Math.round(mx), center_y: Math.round(my), radius: 11, color: COLORS.me })
        if (me.heading != null) {
          // An arrow round the dot showing which way the phone is heading, turned with the map.
          const a = ((me.heading - heading) * Math.PI) / 180
          const at = (len, side) => ({
            x: Math.round(mx + Math.sin(a) * len + Math.cos(a) * side),
            y: Math.round(my - Math.cos(a) * len + Math.sin(a) * side)
          })
          canvas.drawPoly({ data_array: [at(34, 0), at(15, 14), at(15, -14)], color: 0xffffff })
          canvas.drawPoly({ data_array: [at(29, 0), at(16, 9), at(16, -9)], color: COLORS.me })
          canvas.drawCircle({ center_x: Math.round(mx), center_y: Math.round(my), radius: 11, color: COLORS.me })
        }
      } else {
        // Off screen: a small dot on the rim, in the direction of the phone's position.
        const angle = Math.atan2(my - h / 2, mx - w / 2)
        const rx = Math.round(w / 2 + Math.cos(angle) * (w / 2 - 12))
        const ry = Math.round(h / 2 + Math.sin(angle) * (h / 2 - 12))
        canvas.drawCircle({ center_x: rx, center_y: ry, radius: 11, color: 0xffffff })
        canvas.drawCircle({ center_x: rx, center_y: ry, radius: 7, color: COLORS.me })
      }
      return
    }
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

/** The part of the segment a-b inside the rectangle, or null (Liang-Barsky). */
function clipSegment(ax, ay, bx, by, x0, y0, x1, y1) {
  const dx = bx - ax
  const dy = by - ay
  let t0 = 0
  let t1 = 1
  const p = [-dx, dx, -dy, dy]
  const q = [ax - x0, x1 - ax, ay - y0, y1 - ay]
  for (let i = 0; i < 4; i++) {
    if (p[i] === 0) {
      if (q[i] < 0) return null
    } else {
      const t = q[i] / p[i]
      if (p[i] < 0) {
        if (t > t1) return null
        if (t > t0) t0 = t
      } else {
        if (t < t0) return null
        if (t < t1) t1 = t
      }
    }
  }
  return [ax + t0 * dx, ay + t0 * dy, ax + t1 * dx, ay + t1 * dy]
}

/**
 * Street names, put on the part of each road that is on screen, so the ones shown follow the zoom: close
 * in, the streets nearby with their names; far out, only the main roads. The text is horizontal, as Zepp
 * cannot turn it. [this.avoid] are rectangles to keep clear.
 */
MapView.prototype.drawNames = function (project, scale) {
  const { canvas, w, h } = this
  const size = 20
  const minTier = scale < 0.45 ? 2 : scale < 0.9 ? 1 : 0
  const limit = scale < 0.45 ? 5 : scale < 0.9 ? 7 : 10
  const edge = { x0: 25, y0: 45, x1: w - 25, y1: h - 45 }
  const found = []
  for (let k = 0; k < this.map.names.length; k++) {
    const line = this.map.names[k]
    const tier = line[0]
    if (tier < minTier) continue
    const name = line[1]
    const tw = name.length * size * 0.55
    // The longest unbroken stretch of the road that is inside the screen.
    let best = null
    let run = null
    let [px, py] = project(line[2], line[3])
    for (let i = 4; i + 1 < line.length; i += 2) {
      const [x, y] = project(line[i], line[i + 1])
      const seg = clipSegment(px, py, x, y, edge.x0, edge.y0, edge.x1, edge.y1)
      px = x
      py = y
      if (!seg) {
        run = null
        continue
      }
      const len = Math.hypot(seg[2] - seg[0], seg[3] - seg[1])
      if (run && Math.hypot(run.ex - seg[0], run.ey - seg[1]) < 1) {
        run.segs.push({ seg, len })
        run.len += len
      } else {
        run = { segs: [{ seg, len }], len: len, ex: 0, ey: 0 }
      }
      run.ex = seg[2]
      run.ey = seg[3]
      if (!best || run.len > best.len) best = run
    }
    // It has to be long enough to carry the name, or the text spills over the road's ends.
    if (!best || best.len < tw * 0.7) continue
    let half = best.len / 2
    let x = 0
    let y = 0
    for (const s of best.segs) {
      if (half <= s.len) {
        const t = s.len === 0 ? 0 : half / s.len
        x = s.seg[0] + (s.seg[2] - s.seg[0]) * t
        y = s.seg[1] + (s.seg[3] - s.seg[1]) * t
        break
      }
      half -= s.len
    }
    found.push({ name, tier, len: best.len, x, y, tw })
  }
  // Main roads first, then the longest stretches.
  found.sort((p, q) => q.tier - p.tier || q.len - p.len)
  const boxes = (this.avoid || []).map((r) => ({ x1: r.x, y1: r.y, x2: r.x + (r.w || r.n), y2: r.y + (r.h || r.n) }))
  const placed = []
  let shown = 0
  for (let i = 0; i < found.length && shown < limit; i++) {
    const f = found[i]
    const box = { x1: f.x - f.tw / 2, y1: f.y - size / 2, x2: f.x + f.tw / 2, y2: f.y + size / 2 }
    if (box.x1 < edge.x0 || box.x2 > edge.x1 || box.y1 < edge.y0 || box.y2 > edge.y1) continue
    if (boxes.some((b) => box.x1 < b.x2 && box.x2 > b.x1 && box.y1 < b.y2 && box.y2 > b.y1)) continue
    // The same street twice only when far apart, or it reads as clutter.
    if (placed.some((q) => q.name === f.name && Math.hypot(q.x - f.x, q.y - f.y) < 260)) continue
    placed.push({ name: f.name, x: f.x, y: f.y })
    boxes.push(box)
    shown++
    const tx = Math.round(box.x1)
    const ty = Math.round(box.y1)
    // A white outline, so the name can be read over any road or park.
    for (const [dx, dy] of [[-2, 0], [2, 0], [0, -2], [0, 2]]) {
      canvas.drawText({ x: tx + dx, y: ty + dy, text: f.name, text_size: size, color: 0xffffff })
    }
    canvas.drawText({ x: tx, y: ty, text: f.name, text_size: size, color: 0x3c4043 })
  }
}

/**
 * Round map buttons are drawn on the map canvas itself, as Zepp allows only three canvases. Each is a
 * white icon on a dark disc whose top left corner is ([ox], [oy]) and whose side is [n] pixels.
 */
export function drawButton(canvas, ox, oy, n, name, rot) {
  const c = n / 2
  const k = n / 54
  const cx = ox + c
  const cy = oy + c
  canvas.drawCircle({ center_x: Math.round(cx), center_y: Math.round(cy), radius: Math.round(c), color: 0x2b3440 })
  canvas.setPaint({ color: 0xffffff, line_width: Math.max(3, Math.round(4 * k)) })
  const line = (x1, y1, x2, y2) =>
    canvas.drawLine({ x1: Math.round(x1), y1: Math.round(y1), x2: Math.round(x2), y2: Math.round(y2), color: 0xffffff })
  const dot = (r, color) =>
    canvas.drawCircle({ center_x: Math.round(cx), center_y: Math.round(cy), radius: Math.round(r), color })
  if (name === 'plus' || name === 'minus') {
    line(cx - 11 * k, cy, cx + 11 * k, cy)
    if (name === 'plus') line(cx, cy - 11 * k, cx, cy + 11 * k)
  } else if (name === 'locate') {
    // A target: a ring with a dot, and four short ticks.
    dot(11 * k, 0xffffff)
    dot(7 * k, 0x2b3440)
    dot(4 * k, 0xffffff)
    line(cx, cy - 19 * k, cx, cy - 13 * k)
    line(cx, cy + 13 * k, cx, cy + 19 * k)
    line(cx - 19 * k, cy, cx - 13 * k, cy)
    line(cx + 13 * k, cy, cx + 19 * k, cy)
  } else if (name === 'compass') {
    // A needle: the red half points to north, wherever the map has been turned to.
    const a = (-rot * Math.PI) / 180
    const pt = (len, side) => ({
      x: Math.round(cx + Math.sin(a) * len + Math.cos(a) * side),
      y: Math.round(cy - Math.cos(a) * len + Math.sin(a) * side)
    })
    const L = n * 0.34
    const B = n * 0.13
    canvas.drawPoly({ data_array: [pt(L, 0), pt(0, B), pt(0, -B)], color: 0xff5a4f })
    canvas.drawPoly({ data_array: [pt(-L, 0), pt(0, B), pt(0, -B)], color: 0xffffff })
  }
}
