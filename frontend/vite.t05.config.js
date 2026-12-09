import { fileURLToPath } from 'node:url'
import { mergeConfig } from 'vite'
import shared from './vite.config.js'

export default mergeConfig(shared, {
  build: {
    rolldownOptions: {
      input: {
        main: fileURLToPath(new URL('./index.html', import.meta.url)),
        focus: fileURLToPath(new URL('./focus.html', import.meta.url))
      }
    }
  }
})
