// Where the Android app listens. Both the Zepp app (real watch) and the Zepp simulator (through
// `adb forward tcp:8765 tcp:8765`) reach the phone at this address.
export const DEFAULT_HOST = '127.0.0.1:8765'
