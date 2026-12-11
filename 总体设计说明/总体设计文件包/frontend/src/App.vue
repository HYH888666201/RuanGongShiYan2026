<script setup>
import { ref, onMounted } from 'vue'
import { api, refreshCsrf } from './api'
import FocusWorkspace from './focus/FocusWorkspace.vue'
import StatisticsPanel from './statistics/StatisticsPanel.vue'
import BadgePanel from './badge/BadgePanel.vue'
const user=ref(null),busy=ref(false),error=ref(''),notice=ref(''),subjects=ref([]),classes=ref([])
const selectedClass=ref(null), statisticsVersion=ref(0)
const loginForm=ref({username:'student01',password:''}),newName=ref(''),alias=ref('')
const adminClasses=ref([]), accounts=ref([]), className=ref(''), studentId=ref(''), classId=ref(''), teacherId=ref(''), grantIds=ref('')
async function ratingSaved(){user.value=await api('/auth/me');statisticsVersion.value++;await load()}
const roleNames={STUDENT:'学生',TEACHER:'班主任',ADMIN:'管理员'}
async function run(action){if(busy.value)return;busy.value=true;error.value='';notice.value='';try{await action()}catch(e){error.value=e.message}finally{busy.value=false}}
async function load(){
 if(user.value?.nextAction==='COMPLETE_RATING'){location.hash='#/self-review';return}
 location.hash='#/home';subjects.value=await api(user.value.role==='ADMIN'?'/admin/subjects':'/subjects')
 if(user.value.role==='TEACHER')classes.value=await api('/teacher/classes')
 if(user.value.role==='ADMIN'){adminClasses.value=await api('/admin/classes');accounts.value=await api('/admin/accounts')}
}
async function login(){await run(async()=>{user.value=await api('/auth/login',{method:'POST',body:loginForm.value});loginForm.value.password='';await refreshCsrf();await load()})}
async function logout(){await run(async()=>{await api('/auth/logout',{method:'POST'});user.value=null;subjects.value=[];classes.value=[];selectedClass.value=null;location.hash='#/login';await refreshCsrf()})}
async function createSubject(){await run(async()=>{await api('/admin/subjects',{method:'POST',body:{name:newName.value}});newName.value='';await load();notice.value='科目已创建'})}
async function editSubject(s){await run(async()=>{await api('/admin/subjects/'+s.id,{method:'PUT',body:{name:s.name,enabled:s.enabled,version:s.version}});await load();notice.value='科目已保存'})}
async function changeAlias(){await run(async()=>{await api('/student/me/alias',{method:'PUT',body:{alias:alias.value,confirmAnonymous:true}});user.value=await api('/auth/me');notice.value='化名已更新'})}
async function addClass(){await run(async()=>{await api('/admin/classes',{method:'POST',body:{name:className.value}});className.value='';await load();notice.value='班级已创建'})}
async function assignStudent(){await run(async()=>{await api(`/admin/students/${studentId.value}/class`,{method:'PUT',body:{classId:Number(classId.value)}});notice.value='学生班级已更新'})}
async function grantTeacher(){await run(async()=>{const ids=grantIds.value.trim()?grantIds.value.split(',').map(x=>Number(x.trim())):[];if(ids.some(x=>!Number.isSafeInteger(x)||x<1))throw Error('班级编号格式不正确');await api(`/admin/teachers/${teacherId.value}/classes`,{method:'PUT',body:{classIds:ids}});notice.value='教师授权已更新'})}
onMounted(async()=>{try{await refreshCsrf();user.value=await api('/auth/me');await load()}catch(e){if(e.status!==401)error.value=e.message;location.hash='#/login'}})
</script>
<template>
 <header><div class="brand">学习时间管理系统</div><span>课程演示环境</span></header>
 <main>
  <div v-if="error" class="alert error" role="alert">{{error}}</div>
  <div v-if="notice" class="alert" role="status">{{notice}}</div>
  <section v-if="!user" class="login card">
   <h1>登录</h1><p>使用初始化账号进入课程演示系统。</p>
   <form @submit.prevent="login"><label>账号<input v-model="loginForm.username" autocomplete="username" required maxlength="64"></label><label>密码<input v-model="loginForm.password" type="password" autocomplete="current-password" required maxlength="128"></label><button :disabled="busy">{{busy?'正在处理':'登录'}}</button></form>
   <small>账号与本地演示密码见README。页面不自动填入密码。</small>
  </section>
  <template v-else>
   <section class="card identity"><div><h1>{{roleNames[user.role]}}工作台</h1><p>{{user.displayName}}<span v-if="user.alias">　化名：{{user.alias}}</span></p></div><button class="secondary" @click="logout" :disabled="busy">退出登录</button></section>
   <section v-if="user.nextAction==='COMPLETE_RATING'" class="card">
    <h2>请先完成上次专注的自评</h2>
    <FocusWorkspace :student-name="user.displayName" @rating-saved="ratingSaved" />
   </section>
   <template v-else>
    <section v-if="user.role==='STUDENT'" class="card"><h2>我的化名</h2><p>请使用不含真实姓名、学号和联系方式的化名。</p><form class="inline" @submit.prevent="changeAlias"><input v-model="alias" placeholder="2—20位化名" minlength="2" maxlength="20" required><button :disabled="busy">确认匿名并保存</button></form></section>
    <section v-if="user.role==='STUDENT'" class="card"><FocusWorkspace :student-name="user.displayName" @rating-saved="ratingSaved" /></section>
    <StatisticsPanel v-if="user.role==='STUDENT'" :refresh-key="statisticsVersion" />
    <BadgePanel v-if="user.role==='STUDENT'" role="STUDENT" :refresh-key="statisticsVersion" />
    <section v-if="user.role==='TEACHER'" class="card"><h2>我的授权班级</h2><div v-for="c in classes" :key="c.id" class="row"><span>{{c.name}}　学生人数：{{c.studentCount}}</span><button @click="selectedClass=c" :aria-pressed="selectedClass?.id===c.id">查看统计</button></div><p v-if="!classes.length">暂无授权班级。</p></section>
    <StatisticsPanel v-if="user.role==='TEACHER' && selectedClass" :key="selectedClass.id" :classroom="selectedClass" />
    <section v-if="user.role==='ADMIN'" class="card"><h2>班级与授权管理</h2>
     <p v-for="c in adminClasses" :key="c.id">{{c.id}}　{{c.name}}</p>
     <form class="inline" @submit.prevent="addClass"><input v-model="className" required maxlength="80" placeholder="新班级名称"><button :disabled="busy">新增班级</button></form>
     <form class="inline" @submit.prevent="assignStudent"><select v-model="studentId" required><option value="" disabled>选择学生</option><option v-for="a in accounts.filter(x=>x.role==='STUDENT')" :value="a.id">{{a.username}}</option></select><select v-model="classId" required><option value="" disabled>选择班级</option><option v-for="c in adminClasses" :value="c.id">{{c.name}}</option></select><button :disabled="busy">保存学生归属</button></form>
     <form class="inline" @submit.prevent="grantTeacher"><select v-model="teacherId" required><option value="" disabled>选择教师</option><option v-for="a in accounts.filter(x=>x.role==='TEACHER')" :value="a.id">{{a.username}}</option></select><input v-model="grantIds" placeholder="授权班级编号，逗号分隔；空为清空"><button :disabled="busy">替换教师授权</button></form>
    </section>
    <BadgePanel v-if="user.role==='ADMIN'" role="ADMIN" />
    <section class="card"><h2>{{user.role==='ADMIN'?'科目管理':'可用科目'}}</h2>
     <form v-if="user.role==='ADMIN'" class="inline" @submit.prevent="createSubject"><input v-model="newName" placeholder="新科目名称" maxlength="60" required><button :disabled="busy">新增科目</button></form>
     <div v-for="s in subjects" :key="s.id" class="row"><template v-if="user.role==='ADMIN'"><input v-model="s.name" maxlength="60" aria-label="科目名称"><label class="check"><input v-model="s.enabled" type="checkbox">启用</label><button @click="editSubject(s)" :disabled="busy">保存</button></template><span v-else>{{s.name}}</span></div>
    </section>
   </template>
  </template>
 </main>
</template>
