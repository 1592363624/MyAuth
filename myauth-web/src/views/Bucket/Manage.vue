<template>
  <div class="bucket-page">
    <!-- 登录 -->
    <a-card v-if="!token" class="bucket-card">
      <div class="bucket-header">
        <h1>我的配置桶</h1>
        <p>管理员创建配置桶并分配给你，你在这里编辑内容；软件通过公开配置 Key 读取或读写</p>
      </div>
      <a-radio-group v-model="loginType" buttonStyle="solid" style="margin-bottom:20px">
        <a-radio-button value="site">网站账号</a-radio-button>
        <a-radio-button value="soft">软件账号</a-radio-button>
        <a-radio-button value="admin">管理员账号</a-radio-button>
      </a-radio-group>
      <a-form-model v-if="loginType !== 'soft'" :model="loginForm" :label-col="{span:5}" :wrapper-col="{span:16}">
        <a-form-model-item :label="loginType === 'admin' ? '管理员账号' : '网站账号'">
          <a-input v-model="loginForm.username" :placeholder="loginType === 'admin' ? '请输入管理员账号' : '请输入用户名'" />
        </a-form-model-item>
        <a-form-model-item label="密码">
          <a-input-password v-model="loginForm.pass" placeholder="请输入密码" />
        </a-form-model-item>
        <a-form-model-item>
          <a-button type="primary" :loading="loginLoading" @click="doLogin">登录</a-button>
          <a-button v-if="loginType === 'site'" style="margin-left:12px" @click="registerVisible = true">注册网站账号</a-button>
        </a-form-model-item>
      </a-form-model>
      <a-form-model v-else :model="loginForm" :label-col="{span:5}" :wrapper-col="{span:16}">
        <a-form-model-item label="选择软件">
          <a-select v-model="loginForm.skey" allowClear showSearch :filterOption="filterSoftOption" placeholder="请选择软件">
            <a-select-option v-for="item in softList" :key="item.skey" :value="item.skey">{{ item.name }}</a-select-option>
          </a-select>
        </a-form-model-item>
        <a-form-model-item label="账号">
          <a-input v-model="loginForm.user" placeholder="请输入软件账号" />
        </a-form-model-item>
        <a-form-model-item label="密码 / 卡密">
          <a-input-password v-model="loginForm.pass" placeholder="密码" style="width:48%" />
          <a-input v-model="loginForm.ckey" placeholder="或卡密" style="width:50%;margin-left:2%" />
        </a-form-model-item>
        <a-form-model-item>
          <a-button type="primary" :loading="loginLoading" @click="doLogin">登录</a-button>
          <a-button style="margin-left:12px" @click="openSoftRegister">注册软件账号</a-button>
        </a-form-model-item>
      </a-form-model>
    </a-card>

    <!-- 已登录 -->
    <a-card v-else class="bucket-card">
      <div class="bucket-header bucket-header-row">
        <div>
          <h1>我的配置桶</h1>
          <p>当前账号：{{ accountName }}（{{ accountTypeLabel(accountType) }}） · 已分配 {{ buckets.length }} 个桶</p>
        </div>
        <div>
          <a-button v-if="accountType === 'site'" style="margin-right:10px" @click="bindVisible = true">绑定软件账号</a-button>
          <a-button @click="logout">退出登录</a-button>
        </div>
      </div>

      <a-row :gutter="16">
        <a-col :span="6">
          <a-list
            :dataSource="buckets"
            :loading="loading"
            size="small"
            bordered
          >
            <a-list-item slot="renderItem" slot-scope="item" @click="selectBucket(item)" :class="['bucket-item', currentId === item.id ? 'bucket-item-active' : '']">
              <a-list-item-meta :title="item.name" :description="permissionName(item.permission)" />
            </a-list-item>
          </a-list>
          <p class="bucket-hint">没有看到配置桶？请联系管理员分配。</p>
        </a-col>
        <a-col :span="18">
          <a-empty v-if="!bucket" description="请从左侧选择配置桶" />
          <div v-else>
            <div class="bucket-title">
              <h2>{{ bucket.name }}</h2>
              <a-tag color="blue">{{ bucket.content_type === 'json' ? 'JSON' : '文本' }}</a-tag>
              <a-tag color="green">{{ permissionName(bucket.myPermission) }}</a-tag>
              <span class="bucket-hint">最近更新：{{ formatTime(bucket.upd_time) }}</span>
            </div>
            <a-tabs v-model="tab" @change="loadTab">
              <a-tab-pane key="content" tab="配置内容">
                <a-alert
                  v-if="bucket.myPermission < 2"
                  type="info"
                  show-icon
                  style="margin-bottom:12px"
                  message="你只有只读权限，无法修改内容。"
                />
                <a-textarea
                  v-model="contentDraft"
                  :rows="18"
                  :disabled="bucket.myPermission < 2"
                  :placeholder="bucket.content_type === 'json' ? '请输入 JSON 配置内容' : '请输入文本配置内容'"
                />
                <div style="margin-top:12px">
                  <a-button type="primary" :disabled="bucket.myPermission < 2" :loading="saving" @click="saveContent">保存</a-button>
                  <a-button style="margin-left:10px" :disabled="bucket.content_type !== 'json'" @click="validateJson">校验 JSON</a-button>
                  <a-button style="margin-left:10px" :disabled="bucket.content_type !== 'json'" @click="formatJson">格式化</a-button>
                  <span v-if="contentError" style="color:#f5222d;margin-left:12px">{{ contentError }}</span>
                  <span v-else-if="contentOk" style="color:#52c41a;margin-left:12px">JSON 格式正确</span>
                </div>
              </a-tab-pane>

              <a-tab-pane key="members" tab="成员">
                <a-table
                  :columns="memberColumns"
                  :rowKey="row => row.id"
                  :dataSource="members"
                  :pagination="false"
                  size="small"
                  bordered>
                  <span slot="account" slot-scope="text, row">
                    {{ memberAccountLabel(row) }}
                  </span>
                  <span slot="perm" slot-scope="text">{{ permissionName(text) }}</span>
                  <span slot="status" slot-scope="text">
                    <a-tag v-if="text === 1" color="green">有效</a-tag>
                    <a-tag v-else color="red">已移除</a-tag>
                  </span>
                  <span slot="action" slot-scope="text, row">
                    <a-popconfirm v-if="row.status === 1 && bucket.myPermission >= 3" title="确认移除该成员？" @confirm="removeMember(row)">
                      <a>移除</a>
                    </a-popconfirm>
                    <span v-else>-</span>
                  </span>
                </a-table>
                <a-form layout="inline" v-if="bucket.myPermission >= 3" style="margin-top:16px">
                  <a-form-item>
                    <a-select v-model="memberForm.accountType" style="width:140px" @change="onAccountTypeChange">
                      <a-select-option value="site">网站账号</a-select-option>
                      <a-select-option v-if="accountType === 'admin'" value="admin">管理员账号</a-select-option>
                      <a-select-option value="soft">软件账号</a-select-option>
                    </a-select>
                  </a-form-item>
                  <a-form-item>
                    <a-select
                      v-model="memberForm.accountKey"
                      showSearch
                      :filterOption="false"
                      :loading="candidateLoading"
                      placeholder="搜索账号"
                      style="width:240px"
                      @search="onCandidateSearch"
                      @change="onCandidateChange"
                    >
                      <a-select-option v-for="item in candidateOptions" :key="candidateKey(item)" :value="candidateKey(item)">
                        {{ candidateLabel(item) }}
                      </a-select-option>
                    </a-select>
                  </a-form-item>
                  <a-form-item v-if="memberForm.accountType === 'soft'">
                    <a-input v-model="memberForm.userAccount" readonly placeholder="选择账号后自动填充" style="width:180px" />
                  </a-form-item>
                  <a-form-item>
                    <a-select v-model="memberForm.permission" style="width:140px">
                      <a-select-option :value="1">只读</a-select-option>
                      <a-select-option :value="2">可编辑</a-select-option>
                      <a-select-option :value="3">可管理</a-select-option>
                    </a-select>
                  </a-form-item>
                  <a-form-item><a-button type="primary" @click="addMember">添加成员</a-button></a-form-item>
                </a-form>
              </a-tab-pane>

              <a-tab-pane key="keys" tab="配置 Key">
                <a-alert
                  type="info"
                  show-icon
                  style="margin-bottom:12px"
                  message="配置 Key 默认只读；创建为「读写」Key 后，可通过公开接口修改本桶内容。可设过期时间并随时撤销。"
                />
                <a-table
                  :columns="keyColumns"
                  :rowKey="row => row.id"
                  :dataSource="keys"
                  :pagination="false"
                  size="small"
                  bordered>
                  <span slot="key" slot-scope="text">{{ sub(text, 28) }}</span>
                  <span slot="keyType" slot-scope="text">
                    <a-tag v-if="text === 1" color="orange">读写</a-tag>
                    <a-tag v-else>只读</a-tag>
                  </span>
                  <span slot="expire" slot-scope="text">{{ text === -1 ? '永不过期' : formatTime(text) }}</span>
                  <span slot="lastUse" slot-scope="text">{{ text ? formatTime(text) : '从未使用' }}</span>
                  <span slot="action" slot-scope="text, row">
                    <a-button type="link" size="small" :disabled="row.status !== 1" @click="copy(row.config_key)">复制 Key</a-button>
                    <a-button type="link" size="small" :disabled="row.status !== 1" @click="copy(readUrl(row.config_key))">复制读取地址</a-button>
                    <a-button v-if="row.can_write === 1" type="link" size="small" :disabled="row.status !== 1" @click="copy(writeUrl(row.config_key))">复制写入地址</a-button>
                    <a-popconfirm v-if="row.status === 1 && bucket.myPermission >= 3" title="撤销后软件将立即无法读取，确认？" @confirm="revokeKey(row)">
                      <a-button type="danger" size="small">撤销</a-button>
                    </a-popconfirm>
                    <a-tag v-else-if="row.status !== 1" color="red">已撤销</a-tag>
                  </span>
                </a-table>
                <a-form layout="inline" v-if="bucket.myPermission >= 3" style="margin-top:16px">
                  <a-form-item>
                    <a-input v-model="keyForm.name" placeholder="备注名称" style="width:220px" />
                  </a-form-item>
                  <a-form-item>
                    <a-select v-model="keyForm.expireTime" style="width:140px">
                      <a-select-option :value="-1">永不过期</a-select-option>
                      <a-select-option :value="86400">1 天</a-select-option>
                      <a-select-option :value="604800">7 天</a-select-option>
                      <a-select-option :value="2592000">30 天</a-select-option>
                    </a-select>
                  </a-form-item>
                  <a-form-item>
                    <a-select v-model="keyForm.permission" style="width:120px">
                      <a-select-option :value="1">只读</a-select-option>
                      <a-select-option :value="2">读写</a-select-option>
                    </a-select>
                  </a-form-item>
                  <a-form-item><a-button type="primary" @click="createKey">创建 Key</a-button></a-form-item>
                </a-form>
                <pre class="bucket-code">GET  /myauth/bucket/public?key=你的Key
POST /myauth/bucket/public/content?key=你的Key   （仅读写 Key）
Body: {"content": "..."} 或 {"content": { ...JSON... }}
// 返回 { name, contentType, content, data, updateTime }</pre>
              </a-tab-pane>

              <a-tab-pane key="logs" tab="操作日志">
                <a-table
                  :columns="logColumns"
                  :rowKey="row => row.id"
                  :dataSource="logs"
                  :pagination="false"
                  size="small"
                  bordered>
                  <span slot="time" slot-scope="text">{{ formatTime(text) }}</span>
                </a-table>
              </a-tab-pane>
            </a-tabs>
          </div>
        </a-col>
      </a-row>
    </a-card>

    <!-- 网站账号注册 -->
    <a-modal title="注册网站账号" :visible="registerVisible" :confirmLoading="registerLoading" @ok="doRegister" @cancel="registerVisible = false">
      <a-form-model :model="siteReg" :label-col="{span:5}" :wrapper-col="{span:17}">
        <a-form-model-item label="账号"><a-input v-model="siteReg.username" placeholder="3-64 位字母数字" /></a-form-model-item>
        <a-form-model-item label="密码"><a-input-password v-model="siteReg.pass" placeholder="至少 6 位" /></a-form-model-item>
        <a-form-model-item label="昵称"><a-input v-model="siteReg.nickname" placeholder="选填" /></a-form-model-item>
      </a-form-model>
    </a-modal>

    <!-- 绑定软件账号 -->
    <a-modal title="绑定软件账号" :visible="bindVisible" :confirmLoading="bindLoading" @ok="doBind" @cancel="bindVisible = false">
      <p class="bucket-hint">绑定后管理员也可以按软件账号给你分配配置桶。</p>
      <a-form-model :model="bindForm" :label-col="{span:5}" :wrapper-col="{span:17}">
        <a-form-model-item label="选择软件">
          <a-select v-model="bindForm.skey" showSearch :filterOption="filterSoftOption" placeholder="请选择软件">
            <a-select-option v-for="item in softList" :key="item.skey" :value="item.skey">{{ item.name }}</a-select-option>
          </a-select>
        </a-form-model-item>
        <a-form-model-item label="账号"><a-input v-model="bindForm.user" /></a-form-model-item>
        <a-form-model-item label="密码/卡密">
          <a-input-password v-model="bindForm.pass" style="width:48%" />
          <a-input v-model="bindForm.ckey" style="width:50%;margin-left:2%" />
        </a-form-model-item>
      </a-form-model>
    </a-modal>

    <regist-user ref="softRegister" />
  </div>
</template>

<script>
import RegistUser from '@/views/Home/RegistUser'
import { createIsolatedRequest } from '@/utils/helper/IsolatedRequestHelper'

const memberColumns = [
  { title: '账号', dataIndex: 'account', scopedSlots: { customRender: 'account' } },
  { title: '权限', dataIndex: 'permission', width: 100, scopedSlots: { customRender: 'perm' } },
  { title: '状态', dataIndex: 'status', width: 90, scopedSlots: { customRender: 'status' } },
  { title: '操作', dataIndex: 'action', width: 90, scopedSlots: { customRender: 'action' } }
]
const keyColumns = [
  { title: '配置 Key', dataIndex: 'config_key', scopedSlots: { customRender: 'key' } },
  { title: '备注', dataIndex: 'name', width: 130 },
  { title: '类型', dataIndex: 'can_write', width: 80, scopedSlots: { customRender: 'keyType' } },
  { title: '过期时间', dataIndex: 'expire_time', width: 140, scopedSlots: { customRender: 'expire' } },
  { title: '使用次数', dataIndex: 'use_count', width: 90 },
  { title: '最近使用', dataIndex: 'last_use_time', width: 140, scopedSlots: { customRender: 'lastUse' } },
  { title: '操作', dataIndex: 'action', width: 320, scopedSlots: { customRender: 'action' } }
]
const logColumns = [
  { title: '时间', dataIndex: 'add_time', width: 150, scopedSlots: { customRender: 'time' } },
  { title: '账号', dataIndex: 'account_key', width: 160 },
  { title: '动作', dataIndex: 'action', width: 130 },
  { title: 'IP', dataIndex: 'ip', width: 130 },
  { title: '详情', dataIndex: 'detail' }
]

export default {
  name: 'BucketManage',
  components: { RegistUser },
  data () {
    return {
      token: '',
      accountType: 'site',
      accountName: '',
      loginType: 'site',
      loginLoading: false,
      loginForm: { username: '', pass: '', skey: '', user: '', ckey: '' },
      siteReg: { username: '', pass: '', nickname: '' },
      registerVisible: false,
      registerLoading: false,
      bindVisible: false,
      bindLoading: false,
      bindForm: { skey: '', user: '', pass: '', ckey: '' },
      softList: [],
      buckets: [],
      currentId: 0,
      bucket: null,
      tab: 'content',
      contentDraft: '',
      contentError: '',
      contentOk: false,
      saving: false,
      members: [],
      keys: [],
      logs: [],
      candidates: [],
      candidateLoading: false,
      candidateKeyword: '',
      candidateSearchTimer: null,
      candidateSeq: 0,
      selectedCandidate: null,
      memberForm: { accountType: 'site', accountKey: undefined, siteUserId: 0, fromSoftId: 0, userAccount: '', permission: 1 },
      keyForm: { name: '', expireTime: -1, permission: 1 },
      loading: false,
      memberColumns,
      keyColumns,
      logColumns
    }
  },
  computed: {
    candidateOptions () {
      const list = this.candidates
      const selected = this.selectedCandidate
      if (!selected) return list
      const selectedKey = this.candidateKey(selected)
      return list.some(item => this.candidateKey(item) === selectedKey) ? list : [selected].concat(list)
    }
  },
  beforeDestroy () {
    if (this.candidateSearchTimer) clearTimeout(this.candidateSearchTimer)
  },
  mounted () {
    this.loadSoftList()
    const cached = sessionStorage.getItem('bucketSession')
    if (cached) {
      try {
        const info = JSON.parse(cached)
        if (info.token && info.expireTime > Math.floor(Date.now() / 1000)) {
          this.token = info.token
          this.accountType = info.accountType
          this.accountName = info.user
          this.loadBuckets()
        }
      } catch (e) {
        sessionStorage.removeItem('bucketSession')
      }
    }
    const skey = this.$route.query.skey
    if (skey) {
      this.loginForm.skey = skey
      this.loginType = 'soft'
    }
  },
  methods: {
    headers () {
      return { token: this.token }
    },
    request (method, url, options) {
      return createIsolatedRequest(this.$http, '/myauth', () => this.headers())(method, url, options)
    },
    loadSoftList () {
      this.$http.get('/myauth/web/getSoftListSimple').then(res => {
        if (res && res.success) this.softList = res.result || []
      })
    },
    filterSoftOption (input, option) {
      return option.componentOptions.children[0].text.toLowerCase().indexOf(input.toLowerCase()) >= 0
    },
    accountTypeLabel (type) {
      return type === 'site' ? '网站账号' : type === 'admin' ? '管理员账号' : '软件账号'
    },
    doLogin () {
      const f = this.loginForm
      const isSoft = this.loginType === 'soft'
      let url = this.loginType === 'admin' ? '/bucket/login/admin' : '/bucket/login/site'
      let body = { username: f.username, pass: f.pass }
      if (isSoft) {
        url = '/bucket/login/soft'
        body = { skey: f.skey, user: f.user, pass: f.pass, ckey: f.ckey }
        if (!f.skey) {
          this.$message.warning('请选择软件')
          return
        }
        if (!f.user) {
          this.$message.warning('请填写账号')
          return
        }
        if (!f.pass && !f.ckey) {
          this.$message.warning('密码和卡密至少填一项')
          return
        }
      } else if (!f.username || !f.pass) {
        this.$message.warning('请填写账号和密码')
        return
      }
      this.loginLoading = true
      this.$http.post('/myauth' + url, body).then(res => {
        this.loginLoading = false
        if (res && res.success) {
          const result = res.result || {}
          this.token = result.token
          this.accountType = result.accountType
          this.accountName = result.user
          sessionStorage.setItem('bucketSession', JSON.stringify({
            token: this.token, accountType: this.accountType, user: this.accountName, expireTime: result.expireTime
          }))
          this.$message.success('登录成功')
          this.loadBuckets()
        } else {
          this.$message.error((res && res.msg) || '登录失败')
        }
      }).catch(() => { this.loginLoading = false })
    },
    doRegister () {
      if (!this.siteReg.username || !this.siteReg.pass) {
        this.$message.warning('请填写账号和密码')
        return
      }
      this.registerLoading = true
      this.$http.post('/myauth/bucket/register', this.siteReg).then(res => {
        this.registerLoading = false
        if (res && res.success) {
          this.registerVisible = false
          this.$message.success('注册成功，请登录')
          this.loginType = 'site'
          this.loginForm.username = this.siteReg.username
        } else {
          this.$message.error((res && res.msg) || '注册失败')
        }
      }).catch(() => { this.registerLoading = false })
    },
    openSoftRegister () {
      this.$refs.softRegister.openForm()
    },
    doBind () {
      if (!this.bindForm.skey || !this.bindForm.user) {
        this.$message.warning('请选择软件并填写账号')
        return
      }
      this.bindLoading = true
      this.request('post', '/bucket/bindings', { data: this.bindForm }).then(res => {
        this.bindLoading = false
        if (res && res.success) {
          this.bindVisible = false
          this.$message.success('绑定成功')
        } else {
          this.$message.error((res && res.msg) || '绑定失败')
        }
      }).catch(() => { this.bindLoading = false })
    },
    logout () {
      sessionStorage.removeItem('bucketSession')
      this.token = ''
      this.buckets = []
      this.bucket = null
      this.currentId = 0
    },
    loadBuckets () {
      this.loading = true
      this.request('get', '/bucket/buckets').then(res => {
        this.loading = false
        if (res && res.success) {
          this.buckets = res.result || []
          if (this.buckets.length) this.selectBucket(this.buckets[0])
        } else {
          this.handleError(res, '获取配置桶失败')
        }
      }).catch(() => { this.loading = false })
    },
    selectBucket (item) {
      this.currentId = item.id
      this.tab = 'content'
      this.request('get', '/bucket/buckets/' + item.id).then(res => {
        if (res && res.success) {
          this.bucket = res.result
          this.contentDraft = this.bucket.content || ''
          this.contentError = ''
          this.contentOk = false
          this.loadTab()
        } else {
          this.handleError(res, '获取配置桶失败')
        }
      })
    },
    loadTab () {
      if (!this.bucket) return
      if (this.tab === 'members') this.loadMembers()
      else if (this.tab === 'keys') this.loadKeys()
      else if (this.tab === 'logs') this.loadLogs()
    },
    parseJson (showError) {
      try {
        const data = JSON.parse(this.contentDraft)
        this.contentError = ''
        this.contentOk = true
        return data
      } catch (e) {
        this.contentOk = false
        if (showError) this.contentError = e.message
        return undefined
      }
    },
    validateJson () {
      if (!this.contentDraft.trim()) {
        this.contentError = '内容为空'
        return
      }
      this.parseJson(true)
      if (this.contentOk) this.$message.success('JSON 格式正确')
    },
    formatJson () {
      const data = this.parseJson(true)
      if (data !== undefined) this.contentDraft = JSON.stringify(data, null, 2)
    },
    saveContent () {
      if (this.bucket.content_type === 'json' && this.contentDraft.trim() && this.parseJson(true) === undefined) {
        return
      }
      this.saving = true
      this.request('put', '/bucket/buckets/' + this.bucket.id + '/content', { data: { content: this.contentDraft } }).then(res => {
        this.saving = false
        if (res && res.success) {
          this.$message.success('保存成功，软件读取立即生效')
          this.selectBucket({ id: this.bucket.id })
        } else {
          this.handleError(res, '保存失败')
        }
      }).catch(() => { this.saving = false })
    },
    loadMembers () {
      this.request('get', '/bucket/buckets/' + this.bucket.id + '/members').then(res => {
        if (res && res.success) this.members = res.result || []
      })
      this.loadCandidates('')
    },
    loadCandidates (keyword) {
      if (this.bucket.myPermission < 3) return
      if (keyword !== undefined) this.candidateKeyword = keyword
      const seq = ++this.candidateSeq
      this.candidateLoading = true
      this.request('get', '/bucket/buckets/' + this.bucket.id + '/accounts', {
        params: { type: this.memberForm.accountType, keyword: this.candidateKeyword || '' }
      }).then(res => {
        if (seq !== this.candidateSeq) return
        this.candidateLoading = false
        if (res && res.success) {
          this.candidates = (res.result && res.result.records) || []
        } else {
          this.candidates = []
          this.$message.error((res && (res.msg || res.Msg)) || '获取账号列表失败')
        }
      }).catch(() => {
        if (seq !== this.candidateSeq) return
        this.candidateLoading = false
        this.candidates = []
        this.$message.error('获取账号列表失败')
      })
    },
    onAccountTypeChange () {
      this.memberForm.accountKey = undefined
      this.memberForm.siteUserId = 0
      this.memberForm.fromSoftId = 0
      this.memberForm.userAccount = ''
      this.selectedCandidate = null
      this.candidates = []
      this.candidateKeyword = ''
      if (this.candidateSearchTimer) {
        clearTimeout(this.candidateSearchTimer)
        this.candidateSearchTimer = null
      }
      this.loadCandidates('')
    },
    onCandidateSearch (keyword) {
      if (this.candidateSearchTimer) clearTimeout(this.candidateSearchTimer)
      this.candidateSearchTimer = setTimeout(() => {
        this.candidateSearchTimer = null
        this.loadCandidates(keyword)
      }, 300)
    },
    candidateKey (item) {
      // JSON 编码：软件账号可能包含冒号等任意字符，不能用 ':' 拼接再 split
      if (this.memberForm.accountType === 'soft') {
        return JSON.stringify([Number(item.from_soft_id), String(item.user == null ? '' : item.user)])
      }
      return String(item.site_user_id)
    },
    candidateLabel (item) {
      if (this.memberForm.accountType === 'site') return item.nickname || item.username
      if (this.memberForm.accountType === 'admin') {
        return '管理员 / ' + item.user + (item.qq ? '（QQ：' + item.qq + '）' : '')
      }
      return (item.soft_name || '未知软件') + ' / ' + item.user
    },
    memberAccountLabel (row) {
      if (row.account_type === 'site') {
        return row.site_nickname || row.site_username || ('网站账号#' + row.site_user_id)
      }
      if (row.account_type === 'admin') {
        return '管理员 / ' + (row.admin_user || ('管理员#' + row.site_user_id))
      }
      return (row.soft_name || '未知软件') + ' / ' + row.user_account
    },
    onCandidateChange (value) {
      this.selectedCandidate = this.candidates.find(item => this.candidateKey(item) === value) || null
      if (this.memberForm.accountType === 'soft') {
        try {
          const parsed = JSON.parse(value)
          this.memberForm.fromSoftId = Number(parsed[0]) || 0
          this.memberForm.userAccount = parsed[1] == null ? '' : String(parsed[1])
        } catch (e) {
          this.memberForm.fromSoftId = 0
          this.memberForm.userAccount = ''
        }
      } else {
        this.memberForm.siteUserId = Number(value) || 0
      }
    },
    addMember () {
      const isSoft = this.memberForm.accountType === 'soft'
      const body = {
        accountType: this.memberForm.accountType,
        permission: this.memberForm.permission,
        siteUserId: isSoft ? 0 : this.memberForm.siteUserId,
        fromSoftId: isSoft ? this.memberForm.fromSoftId : 0,
        userAccount: isSoft ? this.memberForm.userAccount : ''
      }
      if ((body.accountType !== 'soft' && !body.siteUserId) || (body.accountType === 'soft' && (!body.fromSoftId || !body.userAccount))) {
        this.$message.warning('请选择成员账号')
        return
      }
      this.request('post', '/bucket/buckets/' + this.bucket.id + '/members', { data: body }).then(res => {
        if (res && res.success) {
          this.$message.success('添加成功')
          this.memberForm.accountKey = undefined
          this.memberForm.siteUserId = 0
          this.memberForm.fromSoftId = 0
          this.memberForm.userAccount = ''
          this.selectedCandidate = null
          this.loadMembers()
        } else {
          this.handleError(res, '添加失败')
        }
      })
    },
    removeMember (row) {
      this.request('delete', '/bucket/buckets/' + this.bucket.id + '/members/' + row.id).then(res => {
        if (res && res.success) {
          this.$message.success('已移除')
          this.loadMembers()
        } else {
          this.handleError(res, '移除失败')
        }
      })
    },
    loadKeys () {
      this.request('get', '/bucket/buckets/' + this.bucket.id + '/keys').then(res => {
        if (res && res.success) this.keys = res.result || []
      })
    },
    createKey () {
      this.request('post', '/bucket/buckets/' + this.bucket.id + '/keys', { data: this.keyForm }).then(res => {
        if (res && res.success) {
          this.$message.success('配置 Key 已创建')
          this.copy(res.result.configKey)
          this.loadKeys()
        } else {
          this.handleError(res, '创建失败')
        }
      })
    },
    revokeKey (row) {
      this.request('delete', '/bucket/buckets/' + this.bucket.id + '/keys/' + row.id).then(res => {
        if (res && res.success) {
          this.$message.success('已撤销')
          this.loadKeys()
        } else {
          this.handleError(res, '撤销失败')
        }
      })
    },
    loadLogs () {
      this.request('get', '/bucket/buckets/' + this.bucket.id + '/logs').then(res => {
        if (res && res.success) this.logs = res.result || []
      })
    },
    readUrl (key) {
      return window.location.origin + '/myauth/bucket/public?key=' + key
    },
    writeUrl (key) {
      return window.location.origin + '/myauth/bucket/public/content?key=' + key
    },
    copy (text) {
      const input = document.createElement('textarea')
      input.value = text
      document.body.appendChild(input)
      input.select()
      document.execCommand('copy')
      document.body.removeChild(input)
      this.$message.success('已复制到剪贴板')
    },
    permissionName (permission) {
      return permission >= 3 ? '可管理' : permission >= 2 ? '可编辑' : '只读'
    },
    handleError (res, fallback) {
      // 仅登录态失效时退出配置桶会话；403 多为权限不足等业务提示，不强制退出
      if (res && (res.code === 401 || res.code === 510)) {
        this.logout()
      }
      this.$message.error((res && res.msg) || fallback)
    },
    sub (str, length = 20) {
      if (str == null) return ''
      return String(str).length <= length ? String(str) : String(str).substr(0, length) + '…'
    },
    formatTime (nS) {
      if (!nS) return '-'
      const date = new Date(parseInt(nS) * 1000)
      const pad = n => (n < 10 ? '0' + n : '' + n)
      return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate()) +
        ' ' + pad(date.getHours()) + ':' + pad(date.getMinutes())
    }
  }
}
</script>

<style scoped>
.bucket-page { padding: 16px; }
.bucket-card { max-width: 1320px; margin: 0 auto; }
.bucket-header { margin-bottom: 20px; }
.bucket-header h1 { font-size: 22px; margin-bottom: 8px; }
.bucket-header p { color: #8c8c8c; }
.bucket-header-row { display: flex; align-items: center; justify-content: space-between; }
.bucket-item { cursor: pointer; }
.bucket-item-active { background: #e6f7ff; }
.bucket-title { display: flex; align-items: center; gap: 10px; margin-bottom: 16px; }
.bucket-title h2 { font-size: 18px; margin: 0; }
.bucket-hint { color: #8c8c8c; font-size: 12px; }
.bucket-code { background: #f6f8fa; border: 1px solid #e8e8e8; border-radius: 4px; padding: 10px; margin-top: 12px; white-space: pre-wrap; }
</style>
