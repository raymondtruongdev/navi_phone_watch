import * as hmUI from '@zos/ui'
import { getDeviceInfo } from '@zos/device'
import { px } from '@zos/utils'
import { setPageBrightTime, setWakeUpRelaunch } from '@zos/display'
import { BasePage } from '@zeppos/zml/base-page'

import { MapView, COLORS, scaleFor, drawTurn } from './map'

const { width: W, height: H } = getDeviceInfo()
// Where the traveller is on screen: low, to show more of the road ahead.
const CX = Math.round(W / 2)
const CY = Math.round(H * 0.6)
const PANEL_Y = Math.round(H * 0.7)
const ARROW = Math.round(W * 0.17)

const POLL_MS = 800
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

      this.showGuidance(false)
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
        this.state.timer = setTimeout(() => this.poll(), POLL_MS)
      }
      this.state.busy = true
      this.request({ method: 'GET_STATE' })
        .then(({ result }) => {
          this.state.lastOk = Date.now()
          this.onState(result)
          next()
        })
        .catch(() => {
          this.onState({ st: 'offline' })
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
          this.state.mapId = result.mid
          this.redraw()
        })
        .catch(() => {
          this.state.fetchingMap = false
        })
    },

    showGuidance(on) {
      const { w } = this.state
      const v = on ? true : false
      ;['panel', 'topBox', 'arrow', 'dist', 'street', 'top', 'speed', 'speedBox', 'speedUnit'].forEach((k) => w[k].setProperty(hmUI.prop.VISIBLE, v))
      w.msg.setProperty(hmUI.prop.VISIBLE, !v)
      w.idleTitle.setProperty(hmUI.prop.VISIBLE, !v)
      w.idleBg.setProperty(hmUI.prop.VISIBLE, !v)
      if (!v) {
        // Leave nothing of the last map under the message, and draw it all again when guidance resumes.
        w.mapCanvas.clear({ x: 0, y: 0, w: W, h: H })
        w.arrow.clear({ x: 0, y: 0, w: ARROW, h: ARROW })
        this.state.turn = null
        this.state.heading = null
      }
    },

    onState(s) {
      const { w } = this.state
      if (!s || s.st === 'idle' || s.st === 'offline') {
        this.state.st = null
        this.showGuidance(false)
        w.msg.setProperty(
          hmUI.prop.TEXT,
          s && s.st === 'offline'
            ? 'Cannot reach the phone.\nOpen the Navi Watch app and keep Zepp running.'
            : 'No route yet.\nStart navigation on your phone.'
        )
        return
      }
      this.state.st = s
      this.showGuidance(true)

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
      this.state.view.draw({ x: s.x, y: s.y }, this.state.heading, this.state.scale)
    }
  })
)
