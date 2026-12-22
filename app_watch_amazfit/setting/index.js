AppSettingsPage({
  build(props) {
    return View({ style: { padding: '12px 20px' } }, [
      Text({ paragraph: true, style: { fontSize: '14px', color: '#333' } }, [
        'Address of the Navi Watch phone app. Leave empty for 127.0.0.1:8765.'
      ]),
      TextInput({
        label: 'Phone address',
        placeholder: '127.0.0.1:8765',
        settingsKey: 'host',
        subStyle: { color: '#333', fontSize: '14px' }
      })
    ])
  }
})
