<script setup>
import { onMounted, ref } from 'vue'
import { api, refreshCsrf } from '../api.js'
import FocusWorkspace from './FocusWorkspace.vue'

const account = ref(null)
const username = ref('')
const password = ref('')
const error = ref('')
const busy = ref(false)

function selectAccount(data) {
  if (data.role !== 'STUDENT') throw new Error('请使用学生账号。')
  account.value = data
}

onMounted(async () => {
  try {
    selectAccount(await api('/auth/me'))
  } catch (failure) {
    if (failure.status !== 401) error.value = '本入口需要小组登录模块。' + failure.message
  }
})

async function signIn() {
  busy.value = true
  error.value = ''
  try {
    await refreshCsrf()
    const data = await api('/auth/login', { method: 'POST', body: { username: username.value, password: password.value } })
    await refreshCsrf()
    selectAccount(data)
  } catch (failure) {
    error.value = failure.message
  } finally {
    password.value = ''
    busy.value = false
  }
}
</script>

<template>
  <FocusWorkspace v-if="account" :student-name="account.displayName" />
  <main v-else class="focus-login">
    <h1>学生专注计时</h1>
    <form @submit.prevent="signIn">
      <label>用户名<input v-model.trim="username" autocomplete="username" required></label>
      <label>密码<input v-model="password" type="password" autocomplete="current-password" required></label>
      <button type="submit" :disabled="busy">登录</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
  </main>
</template>

<style scoped>
.focus-login { max-width: 380px; margin: 70px auto; padding: 24px; }
form, label { display: grid; gap: 8px; }
form { gap: 17px; }
input, button { min-height: 38px; }
</style>
