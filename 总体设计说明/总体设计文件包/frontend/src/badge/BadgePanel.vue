<script setup>
import { onMounted, ref, watch } from 'vue'
import { api } from '../api'
const props=defineProps({role:{type:String,required:true},refreshKey:{type:Number,default:0}})
const result=ref(null),rules=ref([]),busy=ref(false),error=ref(''),notice=ref('')
const days=ref(7),name=ref('连续学习勋章'),description=ref('连续7个自然日各有至少一条有效专注记录')
const pending=ref(null)
async function load(){
 error.value='';busy.value=true
 try {
  if(props.role==='ADMIN') rules.value=(await api('/admin/badge-rules')).items
  else result.value=await api('/student/badges')
 } catch(e){error.value=e.message} finally{busy.value=false}
}
async function save(){
 if(busy.value)return
 error.value='';notice.value=''
 if(!Number.isInteger(days.value)||days.value<1){error.value='连续学习天数必须为正整数';return}
 const body={consecutiveDays:days.value,name:name.value.trim(),description:description.value.trim()}
 const serialized=JSON.stringify(body)
 if(!pending.value||pending.value.body!==serialized)pending.value={body:serialized,key:crypto.randomUUID()}
 busy.value=true
 try {
  await api('/admin/badge-rules',{method:'POST',body,idempotencyKey:pending.value.key})
  rules.value=(await api('/admin/badge-rules')).items
  pending.value=null
  notice.value='新规则已保存，将在下一轮连续学习生效，历史规则和勋章保持原样。'
 }catch(e){error.value=e.message}finally{busy.value=false}
}
function visibleTime(value){return new Intl.DateTimeFormat('zh-CN',{timeZone:'Asia/Shanghai',dateStyle:'medium',timeStyle:'short'}).format(new Date(value))}
onMounted(load)
watch(()=>props.refreshKey,load)
</script>
<template>
 <section class="card badges">
  <div class="heading"><h2>{{role==='ADMIN'?'勋章规则管理':'我的勋章'}}</h2><button type="button" class="secondary" :disabled="busy" @click="load">刷新勋章</button></div>
  <p v-if="busy" role="status">正在处理…</p>
  <p v-if="error" class="alert error" role="alert">{{error}}</p>
  <p v-if="notice" class="alert" role="status">{{notice}}</p>
  <template v-if="role==='ADMIN'">
   <p>新规则在下一轮连续学习生效；当前轮次和已获得的勋章保留原规则。</p>
   <form @submit.prevent="save" class="badge-form">
    <label>连续学习天数<input v-model.number="days" type="number" min="1" max="2147483647" step="1" required></label>
    <label>勋章名称<input v-model="name" maxlength="60" required></label>
    <label>勋章说明<textarea v-model="description" maxlength="255" required></textarea></label>
    <button :disabled="busy" type="submit">保存新规则</button>
   </form>
   <h3>规则版本</h3>
   <p v-if="!rules.length&&!busy">暂无规则。</p>
   <article v-for="rule in rules" :key="rule.ruleVersionId">
    <strong>{{rule.name}} · 连续{{rule.consecutiveDays}}天</strong>
    <p>{{rule.description}}</p><small>版本{{rule.ruleVersionId}} · {{visibleTime(rule.createdAt)}}</small>
   </article>
  </template>
  <template v-else-if="result">
   <p v-if="result.latestRule">最新规则：{{result.latestRule.name}}，连续{{result.latestRule.consecutiveDays}}天。{{result.latestRule.description}}</p>
   <p v-if="result.currentStreak">本轮已连续学习{{result.currentStreak.days}}天（{{result.currentStreak.firstDate}}至{{result.currentStreak.lastDate}}）；本轮目标{{result.currentStreak.rule.consecutiveDays}}天。</p>
   <p v-else>目前没有进行中的连续学习轮次。</p>
   <p>勋章在每天中午12:00检查截至前一天的记录后更新；补交自评可在后续检查中追溯补发。</p>
   <p v-if="!result.awards.length">暂未获得勋章。</p>
   <article v-for="award in result.awards" :key="award.awardId">
    <strong>{{award.name}} · 连续{{award.consecutiveDays}}天</strong><p>{{award.description}}</p>
    <small>获得时间：{{visibleTime(award.awardedAt)}}</small>
   </article>
  </template>
 </section>
</template>
<style scoped>
.heading{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap}.badge-form{display:grid;gap:12px;max-width:650px}.badge-form label{display:grid;gap:6px}.badge-form input,.badge-form textarea{padding:9px;border:1px solid #b7c9db;border-radius:6px}.badge-form textarea{min-height:75px}article{border-top:1px solid #dbe3ea;padding:14px 0}article p{margin:7px 0}small{color:#526779}
</style>
