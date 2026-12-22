import * as hmUI from '@zos/ui'
import { getDeviceInfo } from '@zos/device'
import { px } from '@zos/utils'
import { setPageBrightTime, setWakeUpRelaunch } from '@zos/display'
import { BasePage } from '@zeppos/zml/base-page'

import { MapView, COLORS, scaleFor, drawTurn, drawButton } from './map'

const { width: W, height: H } = getDeviceInfo()
// Where the traveller is on screen: low, to show more of the road ahead.
const CX = Math.round(W / 2)
const CY = Math.round(H * 0.6)
const PANEL_Y = Math.round(H * 0.7)
const ARROW = Math.round(W * 0.17)

const POLL_MS = 800
// Browsing changes slowly, so the phone is asked less often.
const BROWSE_POLL_MS = 2000
const MIN_SCALE = 0.2
const MAX_SCALE = 5
const PAN_LIMIT = 550
// A touch this far from the middle, as a share of the radius, is on the rim, where a swipe turns the map.
const RIM_FROM = 0.8
const STALE_AFTER = 5000

function distanceText(m) {
  if (m == null) return ''
  if (m < 1000) return `${Math.max(0, Math.round(m / 10) * 10)} m`
  return `${(m / 1000).toFixed(1)} km`
}


Page(
  BasePage({
    state: {
      mapId: -1,
      fetchingMap: false,
      busy: false,
      timer: null,
      lastOk: 0,
      st: null,
      heading: null,
      scale: 1.5,
      turn: null,
      view: null,
      mode: null,
      // Browsing: the middle of the screen in metres from the map's anchor, turn in degrees, pixels per metre.
      bx: 0,
      by: 0,
      rot: 0,
      bscale: 1,
      lastDraw: 0,
      w: {}
    },

    onInit() {
      try {
        // Keep the screen on while guiding.
        setPageBrightTime({ brightTime: 600000 })
        setWakeUpRelaunch({ relaunch: true })
      } catch (e) {
        // Not available on every device; the screen then dims as usual.
      }
    },

    build() {
      console.log('navi build v2 ' + W + 'x' + H)
      const w = this.state.w
      hmUI.createWidget(hmUI.widget.FILL_RECT, { x: 0, y: 0, w: W, h: H, color: COLORS.bg })
      w.mapCanvas = hmUI.createWidget(hmUI.widget.CANVAS, { x: 0, y: 0, w: W, h: H })
      this.state.view = new MapView(w.mapCanvas, W, H, CX, CY)

      // The bottom panel: turn arrow, distance and street.
      w.panel = hmUI.createWidget(hmUI.widget.FILL_RECT, {
        x: 0,
        y: PANEL_Y,
        w: W,
        h: H - PANEL_Y,
        color: 0x101418,
        alpha: 235
      })
      w.arrow = hmUI.createWidget(hmUI.widget.CANVAS, {
        x: Math.round(W * 0.2),
        y: PANEL_Y + px(6),
        w: ARROW,
        h: ARROW
      })
      w.dist = hmUI.createWidget(hmUI.widget.TEXT, {
        x: Math.round(W * 0.2) + ARROW + px(10),
        y: PANEL_Y + px(8),
        w: Math.round(W * 0.6) - ARROW,
        h: px(60),
        color: 0xffffff,
        text_size: px(50),
        align_h: hmUI.align.LEFT,
        align_v: hmUI.align.CENTER_V,
        text: ''
      })
      w.street = hmUI.createWidget(hmUI.widget.TEXT, {
        x: Math.round(W * 0.2),
        y: PANEL_Y + ARROW + px(10),
        w: Math.round(W * 0.6),
        h: px(38),
        color: 0xffd23f,
        text_size: px(30),
        align_h: hmUI.align.CENTER_H,
        align_v: hmUI.align.CENTER_V,
        text_style: hmUI.text_style.ELLIPSIS,
        text: ''
      })

      // Arrival time, distance left and duration, along the top edge.
      w.topBox = hmUI.createWidget(hmUI.widget.FILL_RECT, {
        x: Math.round(W * 0.22),
        y: Math.round(H * 0.04),
        w: Math.round(W * 0.56),
        h: px(42),
        radius: px(21),
        color: 0xffffff,
        alpha: 230
      })
      w.top = hmUI.createWidget(hmUI.widget.TEXT, {
        x: Math.round(W * 0.25),
        y: Math.round(H * 0.04),
        w: Math.round(W * 0.5),
        h: px(42),
        color: 0x1d2733,
        text_size: px(26),
        align_h: hmUI.align.CENTER_H,
        align_v: hmUI.align.CENTER_V,
        text: ''
      })

      // Speed, on the left like the phone shows it.
      w.speedBox = hmUI.createWidget(hmUI.widget.FILL_RECT, {
        x: Math.round(W * 0.04),
        y: Math.round(H * 0.4),
        w: px(78),
        h: px(78),
        radius: px(16),
        color: 0xffffff
      })
      w.speed = hmUI.createWidget(hmUI.widget.TEXT, {
        x: Math.round(W * 0.04),
        y: Math.round(H * 0.4) + px(8),
        w: px(78),
        h: px(40),
        color: 0x101418,
        text_size: px(38),
        align_h: hmUI.align.CENTER_H,
        align_v: hmUI.align.CENTER_V,
        text: '0'
      })
      w.speedUnit = hmUI.createWidget(hmUI.widget.TEXT, {
        x: Math.round(W * 0.04),
        y: Math.round(H * 0.4) + px(48),
        w: px(78),
        h: px(24),
        color: 0x5b6672,
        text_size: px(20),
        align_h: hmUI.align.CENTER_H,
        align_v: hmUI.align.CENTER_V,
        text: 'km/h'
      })

      // Browsing: zoom, turn the map, and back to the phone's position. Dragging the map moves it.
      // Round buttons with drawn icons, no words: zoom in, zoom out, a compass that shows where north is
      // (tap to turn the map), and a target that brings the map back to the phone's position. They are
      // drawn on the map canvas, so touches on it are sorted out here.
      const BTN = px(54)
      // Placed along the rim of the round screen: zoom on the left, compass and target on the right.
      const RIM = W / 2 - BTN / 2 - px(14)
      const onRim = (name, degrees, fn) => {
        const a = (degrees * Math.PI) / 180
        return {
          name,
          n: BTN,
          x: Math.round(W / 2 + RIM * Math.cos(a) - BTN / 2),
          y: Math.round(H / 2 - RIM * Math.sin(a) - BTN / 2),
          fn
        }
      }
      this.state.buttons = [
        onRim('plus', 166, () => this.zoom(1.4)),
        onRim('minus', 194, () => this.zoom(1 / 1.4)),
        onRim('compass', 14, () => this.turn()),
        onRim('locate', -14, () => this.locate())
      ]
      const hit = (info) =>
        this.state.buttons.find((b) => info.x >= b.x && info.x <= b.x + b.n && info.y >= b.y && info.y <= b.y + b.n)
      // One finger on the map: drag to move it. Tap twice quickly to zoom in; tap twice and keep the finger
      // down, then drag up or down to zoom in or out (Zepp gives a single touch point, so no pinching).
      let last = null
      let pressed = null
      let tapAt = 0
      let zoomFrom = null
      let moved = false
      let turning = null
      // Degrees clockwise from straight up of a touch, as seen from the middle of the screen.
      const angleOf = (info) => (Math.atan2(info.x - W / 2, -(info.y - H / 2)) * 180) / Math.PI
      w.mapCanvas.addEventListener(hmUI.event.CLICK_DOWN, (info) => {
        if (this.state.mode !== 'browse') return
        moved = false
        pressed = hit(info) || null
        last = null
        zoomFrom = null
        turning = null
        if (pressed) return
        if (Math.hypot(info.x - W / 2, info.y - H / 2) > (W / 2) * RIM_FROM) {
          turning = { angle: angleOf(info), rot: this.state.rot }
          return
        }
        if (Date.now() - tapAt < 350) zoomFrom = { y: info.y, scale: this.state.bscale }
        else last = { x: info.x, y: info.y }
      })
      w.mapCanvas.addEventListener(hmUI.event.MOVE, (info) => {
        if (this.state.mode !== 'browse') return
        if (turning) {
          // The map turns with the finger: clockwise on the rim turns it clockwise.
          let d = angleOf(info) - turning.angle
          d = ((d + 540) % 360) - 180
          this.state.rot = Math.round(((turning.rot - d) % 360 + 360) % 360)
          if (Date.now() - this.state.lastDraw > 120) this.redraw()
        } else if (zoomFrom) {
          if (Math.abs(info.y - zoomFrom.y) > 6) moved = true
          // Dragging up zooms in; about 140 pixels doubles the scale.
          const scale = zoomFrom.scale * Math.pow(2, (zoomFrom.y - info.y) / 140)
          this.state.bscale = Math.min(MAX_SCALE, Math.max(MIN_SCALE, scale))
          if (Date.now() - this.state.lastDraw > 120) this.redraw()
        } else if (last) {
          if (Math.abs(info.x - last.x) + Math.abs(info.y - last.y) > 3) moved = true
          this.pan(info.x - last.x, info.y - last.y)
          last = { x: info.x, y: info.y }
        }
      })
      w.mapCanvas.addEventListener(hmUI.event.CLICK_UP, (info) => {
        const b = pressed
        const wasZoom = zoomFrom
        const wasTurning = turning
        pressed = null
        last = null
        zoomFrom = null
        turning = null
        if (wasTurning) {
          this.redraw()
          return
        }
        if (b) {
          if (hit(info) === b) b.fn()
          return
        }
        if (wasZoom && !moved) {
          // Second tap with no drag: zoom in a step.
          tapAt = 0
          this.zoom(1.8)
          return
        }
        tapAt = moved ? 0 : Date.now()
        // The last bit of a drag may have been skipped by the limit on drawing.
        this.redraw()
      })

      // Shown instead of the map when nothing is being guided: a plain screen that covers everything.
      w.idleBg = hmUI.createWidget(hmUI.widget.FILL_RECT, { x: 0, y: 0, w: W, h: H, color: 0x101418 })
      w.idleTitle = hmUI.createWidget(hmUI.widget.TEXT, {
        x: Math.round(W * 0.12),
        y: Math.round(H * 0.27),
        w: Math.round(W * 0.76),
        h: px(60),
        color: 0xffffff,
        text_size: px(44),
        align_h: hmUI.align.CENTER_H,
        align_v: hmUI.align.CENTER_V,
        text: 'Navi Watch'
      })
      w.msg = hmUI.createWidget(hmUI.widget.TEXT, {
        x: Math.round(W * 0.14),
        y: Math.round(H * 0.4),
        w: Math.round(W * 0.72),
        h: Math.round(H * 0.3),
        color: 0xb0b7c0,
        text_size: px(30),
        align_h: hmUI.align.CENTER_H,
        align_v: hmUI.align.TOP,
        text_style: hmUI.text_style.WRAP,
        text: 'Connecting to phone...'
      })

      this.setMode('idle')
      this.poll()
    },

    onDestroy() {
      if (this.state.timer) clearTimeout(this.state.timer)
      this.state.timer = null
      this.state.dead = true
    },

    // One request at a time, the next one scheduled when the last has answered, so a slow Bluetooth link
    // never piles them up.
    poll() {
      if (this.state.dead) return
      const next = () => {
        if (this.state.dead) return
        this.state.busy = false
        this.state.timer = setTimeout(
          () => this.poll(),
          this.state.mode === 'browse' ? BROWSE_POLL_MS : POLL_MS
        )
      }
      this.state.busy = true
      this.request({ method: 'GET_STATE' })
        .then(({ result }) => {
          this.state.lastOk = Date.now()
          this.state.misses = 0
          this.onState(result)
          next()
        })
        .catch(() => {
          // One missed answer is not worth a message; the link to the phone often hiccups.
          this.state.misses = (this.state.misses || 0) + 1
          if (this.state.misses >= 3) this.onState({ st: 'offline' })
          next()
        })
    },

    fetchMap(id) {
      if (this.state.fetchingMap) return
      this.state.fetchingMap = true
      this.request({ method: 'GET_MAP' })
        .then(({ result }) => {
          this.state.fetchingMap = false
          if (!result || !result.route) return
          console.log('map', result.mid, result.roads.length, 'roads', result.route.length, 'route runs')
          this.state.view.setMap(result)
          this.state.anchor = result.lat != null ? { lat: result.lat, lon: result.lon } : null
          this.state.mapId = result.mid
          if (this.state.mode === 'browse') this.resetBrowse()
          this.redraw()
        })
        .catch(() => {
          this.state.fetchingMap = false
        })
    },

    // 'nav': guidance with the turn panel. 'browse': the map alone, to look around. 'idle': a message.
    setMode(mode) {
      const { w } = this.state
      const group = (keys, on) => keys.forEach((k) => w[k].setProperty(hmUI.prop.VISIBLE, on))
      group(
        ['panel', 'topBox', 'arrow', 'dist', 'street', 'top', 'speed', 'speedBox', 'speedUnit'],
        mode === 'nav'
      )
      group(['idleBg', 'idleTitle', 'msg'], mode === 'idle')
      if (mode === 'idle') {
        // Leave nothing of the last map under the message, and draw it all again when it comes back.
        w.mapCanvas.clear({ x: 0, y: 0, w: W, h: H })
        w.arrow.clear({ x: 0, y: 0, w: ARROW, h: ARROW })
        this.state.turn = null
        this.state.heading = null
      }
      if (mode !== this.state.mode) {
        this.state.mode = mode
        // The traveller sits low on the screen while guiding, in the middle while browsing.
        this.state.view.cy = mode === 'browse' ? Math.round(H / 2) : CY
        if (mode === 'browse') this.resetBrowse()
      }
    },

    resetBrowse() {
      const s = this.state.st
      const here = s && s.x != null && Math.abs(s.x) < 500 && Math.abs(s.y) < 500
      this.state.bx = here ? s.x : 0
      this.state.by = here ? s.y : 0
      this.state.rot = 0
      this.state.bscale = 1
    },

    zoom(factor) {
      this.state.bscale = Math.min(MAX_SCALE, Math.max(MIN_SCALE, this.state.bscale * factor))
      this.redraw()
    },

    turn() {
      this.state.rot = (this.state.rot + 45) % 360
      this.redraw()
    },

    locate() {
      const s = this.state.st
      if (!s || s.x == null) return
      if (Math.abs(s.x) < PAN_LIMIT && Math.abs(s.y) < PAN_LIMIT) {
        this.state.bx = s.x
        this.state.by = s.y
      } else {
        // The phone's map is somewhere else, so there is nothing to show at its position: go back to the
        // part the phone is showing and say so.
        this.state.bx = 0
        this.state.by = 0
        hmUI.showToast({ text: 'Move the map on the phone to your position' })
      }
      this.redraw()
    },

    // A finger dragging the map by (dx, dy) pixels moves its middle the other way, in the turned frame.
    pan(dx, dy) {
      const { bscale, rot } = this.state
      const r = (-dx / bscale) * 1
      const f = dy / bscale
      const a = (rot * Math.PI) / 180
      this.state.bx = Math.max(-PAN_LIMIT, Math.min(PAN_LIMIT, this.state.bx + r * Math.cos(a) + f * Math.sin(a)))
      this.state.by = Math.max(-PAN_LIMIT, Math.min(PAN_LIMIT, this.state.by - r * Math.sin(a) + f * Math.cos(a)))
      // Drawing a whole map is slow, so a drag is drawn a few times a second.
      const now = Date.now()
      if (now - this.state.lastDraw > 120) this.redraw()
    },

    onState(s) {
      const { w } = this.state
      if (!s || s.st === 'idle' || s.st === 'offline') {
        this.state.st = null
        this.setMode('idle')
        w.msg.setProperty(
          hmUI.prop.TEXT,
          s && s.st === 'offline'
            ? 'Cannot reach the phone.\nOpen the Navi Watch app and keep Zepp running.'
            : 'Open the Navi Watch app on your phone to see the map here.'
        )
        return
      }
      // The phone says exactly where it is; put that on the map held here, which may be an earlier one than
      // the phone has by now.
      const anchor = this.state.anchor
      if (s.lat != null && anchor) {
        const perDegree = (Math.PI / 180) * 6371000
        s.x = (s.lon - anchor.lon) * perDegree * Math.cos((anchor.lat * Math.PI) / 180)
        s.y = (s.lat - anchor.lat) * perDegree
      }
      const previous = this.state.st
      this.state.st = s

      if (s.st === 'browse') {
        this.setMode('browse')
        if (s.mid !== this.state.mapId) {
          // A different part of the map: the old position means nothing in it.
          this.fetchMap(s.mid)
        } else if (!previous || previous.st !== 'browse' || previous.x !== s.x || previous.y !== s.y) {
          this.redraw()
        }
        return
      }

      this.setMode('nav')

      // Turn the map smoothly towards the new heading instead of jumping.
      const target = s.b || 0
      if (this.state.heading == null) this.state.heading = target
      else {
        const diff = ((target - this.state.heading + 540) % 360) - 180
        this.state.heading = (this.state.heading + diff * 0.6 + 360) % 360
      }
      const wantScale = scaleFor(s.spd || 0)
      this.state.scale += (wantScale - this.state.scale) * 0.3

      if (s.mid !== this.state.mapId) this.fetchMap(s.mid)

      const turn = s.st === 'arrived' ? 'arrive' : s.tn || 'straight'
      if (turn !== this.state.turn) {
        this.state.turn = turn
        drawTurn(w.arrow, ARROW, turn)
      }
      w.dist.setProperty(
        hmUI.prop.TEXT,
        s.st === 'arrived' ? 'Arrived' : s.st === 'reroute' ? 'Rerouting' : distanceText(s.d)
      )
      w.street.setProperty(hmUI.prop.TEXT, s.str || '')
      w.speed.setProperty(hmUI.prop.TEXT, String(s.spd || 0))
      w.top.setProperty(hmUI.prop.TEXT, `${s.eta} · ${distanceText(s.rem)} · ${s.min}'`)
      this.redraw()
    },

    redraw() {
      const s = this.state.st
      if (!s) return
      this.state.lastDraw = Date.now()
      if (this.state.mode === 'browse') {
        const { bx, by, rot, bscale } = this.state
        const me = s.x != null ? { x: s.x, y: s.y, heading: s.b } : null
        this.state.view.avoid = this.state.buttons
        this.state.view.draw({ x: bx, y: by }, rot, bscale, me)
        this.state.buttons.forEach((b) => drawButton(this.state.w.mapCanvas, b.x, b.y, b.n, b.name, rot))
        return
      }
      // Guidance covers the bottom, the top and the left with its panels; names stay off them.
      this.state.view.avoid = [
        { x: 0, y: PANEL_Y, w: W, h: H - PANEL_Y },
        { x: Math.round(W * 0.2), y: 0, w: Math.round(W * 0.6), h: Math.round(H * 0.14) },
        { x: 0, y: Math.round(H * 0.36), w: Math.round(W * 0.3), h: Math.round(H * 0.2) }
      ]
      this.state.view.draw({ x: s.x, y: s.y }, this.state.heading, this.state.scale)
    }
  })
)
