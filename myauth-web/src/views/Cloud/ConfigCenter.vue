<template>
  <div class="cloud-page">
    <a-card v-if="!token" class="cloud-card">
      <div class="cloud-header">
        <h1>我的配置中心</h1>
        <p>使用软件账号登录，跨电脑同步配置；文件仅对你的账号可见，除非你主动共享</p>
      </div>
      <a-form-model :model="loginForm" :label-col="{span:5}" :wrapper-col="{span:16}">
        <a-form-model-item label="软件标识" required>
          <a-input v-model="loginForm.skey" placeholder="请输入 skey" />
        </a-form-model-item>
        <a-form-model-item label="账号" required>
          <a-input v-model="loginForm.user" placeholder="请输入账号" />
        </a-form-model-item>
        <a-form-model-item label="密码 / 卡密" required>
          <a-input-password v-model="loginForm.pass" placeholder="密码" style="width:48%" />
          <a-input v-model="loginForm.ckey" placeholder="或卡密" style="width:50%;margin-left:2%" />
        </a-form-model-item>
        <a-form-model-item>
          <a-button type="primary" :loading="loginLoading" @click="doLogin">登录</a-button>
        </a-form-model-item>
      </a-form-model>
    </a-card>

    <a-card v-else class="cloud-card">
      <div class="cloud-header cloud-header-row">
        <div>
          <h1>我的配置中心</h1>
          <p>已登录：{{ account }} · {{ skey }}</p>
        </div>
        <a-button @click="logout">退出登录</a-button>
      </div>

      <a-tabs v-model="activeTab" @change="loadCurrent">
        <a-tab-pane key="files" tab="我的文件">
          <a-form layout="inline" style="margin-bottom:12px">
            <a-form-item>
              <a-upload
                :fileList="uploadList"
                :beforeUpload="beforeUpload"
                :showUploadList="false"
              >
                <a-button icon="upload" :loading="uploading">选择文件上传</a-button>
              </a-upload>
            </a-form-item>
            <a-form-item>
              <a-select v-model="uploadSpaceId" placeholder="个人空间" allowClear style="width:180px">
                <a-select-option :value="0">个人空间</a-select-option>
                <a-select-option v-for="s in spaces" :key="s.id" :value="s.id">{{ s.name }}</a-select-option>
              </a-select>
            </a-form-item>
            <a-form-item>
              <a-input v-model="uploadDesc" placeholder="备注（选填）" style="width:220px" />
            </a-form-item>
            <a-form-item>
              <a-button type="primary" :disabled="!uploadFile" :loading="uploading" @click="doUpload">上传</a-button>
            </a-form-item>
          </a-form>
          <a-alert
            v-if="uploadFile"
            type="info"
            show-icon
            style="margin-bottom:12px"
            :message="'待上传：' + uploadFile.name + '（' + formatSize(uploadFile.size) + '）'"
          />
          <a-table
            :columns="fileColumns"
            :rowKey="row => row.id"
            :dataSource="files"
            :pagination="false"
            :loading="loading"
            size="small"
            bordered
            :scroll="{ x: 900 }"
          >
            <span slot="fileName" slot-scope="text, row">
              <a-tooltip><span slot="title">{{ row.fileName }}</span>{{ sub(row.fileName, 26) }}</a-tooltip>
            </span>
            <span slot="size" slot-scope="text">{{ formatSize(text) }}</span>
            <span slot="audit" slot-scope="text">{{ auditDesc(text) }}</span>
            <span slot="time" slot-scope="text">{{ formatTime(text) }}</span>
            <span slot="action" slot-scope="text, row">
              <a-button type="primary" size="small" :disabled="!row.canDownload" @click="doDownload(row)">下载</a-button>
              <a-button size="small" style="margin-left:6px" :disabled="!row.canDownload" @click="openShare(row)">分享</a-button>
              <a-popconfirm v-if="row.canManage" title="确认删除该文件？" @confirm="deleteFile(row)">
                <a-button type="danger" size="small" style="margin-left:6px">删除</a-button>
              </a-popconfirm>
            </span>
          </a-table>
        </a-tab-pane>

        <a-tab-pane key="spaces" tab="共享空间">
          <a-form layout="inline" style="margin-bottom:12px">
            <a-form-item><a-input v-model="spaceForm.name" placeholder="空间名称" /></a-form-item>
            <a-form-item><a-input v-model="spaceForm.description" placeholder="说明（选填）" /></a-form-item>
            <a-form-item><a-button type="primary" @click="createSpace">新建空间</a-button></a-form-item>
          </a-form>
          <a-table
            :columns="spaceColumns"
            :rowKey="row => row.id"
            :dataSource="spaces"
            :pagination="false"
            size="small"
            bordered
          >
            <span slot="time" slot-scope="text">{{ formatTime(text) }}</span>
            <span slot="action" slot-scope="text, row">
              <a-button v-if="row.ownerUser === account" size="small" @click="openGrant(row)">授权</a-button>
              <a-button size="small" style="margin-left:6px" @click="viewSpace(row)">查看文件</a-button>
            </span>
          </a-table>
        </a-tab-pane>

        <a-tab-pane key="shares" tab="分享链接">
          <a-table
            :columns="shareColumns"
            :rowKey="row => row.id"
            :dataSource="shares"
            :pagination="false"
            size="small"
            bordered
          >
            <span slot="link" slot-scope="text">
              <a :href="text" target="_blank">{{ sub(text, 42) }}</a>
            </span>
            <span slot="status" slot-scope="text">{{ shareStatus(text) }}</span>
            <span slot="time" slot-scope="text">{{ formatTime(text) }}</span>
            <span slot="action" slot-scope="text, row">
              <a-button size="small" @click="copy(row.share_token || row.shareToken)">复制</a-button>
              <a-popconfirm title="停用后链接立即失效，确认？" @confirm="disableShare(row)">
                <a-button size="small" style="margin-left:6px">停用</a-button>
              </a-popconfirm>
            </span>
          </a-table>
        </a-tab-pane>

        <a-tab-pane key="requests" tab="下载申请">
          <a-table
            :columns="requestColumns"
            :rowKey="row => row.id"
            :dataSource="requests"
            :pagination="false"
            size="small"
            bordered
          >
            <span slot="status" slot-scope="text">{{ auditDesc(text) }}</span>
            <span slot="time" slot-scope="text">{{ formatTime(text) }}</span>
            <span slot="action" slot-scope="text, row">
              <a-button v-if="row.downloadUrl" type="primary" size="small" :href="row.downloadUrl">下载</a-button>
              <span v-else>{{ row.auditRemark || '等待管理员审核' }}</span>
            </span>
          </a-table>
        </a-tab-pane>
      </a-tabs>
    </a-card>

    <a-modal title="创建分享链接" :visible="shareVisible" @ok="submitShare" @cancel="shareVisible = false">
      <a-form-model :model="shareForm" :label-col="{span:6}" :wrapper-col="{span:16}">
        <a-form-model-item label="有效期(秒)">
          <a-input-number v-model="shareForm.expireTime" :min="-1" style="width:100%" />
          <span class="cloud-tip">-1 表示永不过期</span>
        </a-form-model-item>
        <a-form-model-item label="下载次数">
          <a-input-number v-model="shareForm.maxDownloads" :min="-1" style="width:100%" />
          <span class="cloud-tip">-1 表示不限次数</span>
        </a-form-model-item>
      </a-form-model>
    </a-modal>

    <a-modal title="授权成员" :visible="grantVisible" @ok="submitGrant" @cancel="grantVisible = false">
      <a-form-model :model="grantForm" :label-col="{span:6}" :wrapper-col="{span:16}">
        <a-form-model-item label="成员账号"><a-input v-model="grantForm.granteeUser" /></a-form-model-item>
        <a-form-model-item label="权限">
          <a-select v-model="grantForm.permission">
            <a-select-option :value="1">仅下载</a-select-option>
            <a-select-option :value="2">仅上传</a-select-option>
            <a-select-option :value="3">上传和下载</a-select-option>
          </a-select>
        </a-form-model-item>
        <a-form-model-item label="过期时间(秒)">
          <a-input-number v-model="grantForm.expireTime" :min="-1" style="width:100%" />
          <span class="cloud-tip">-1 表示永久有效；也可填 Unix 时间戳</span>
        </a-form-model-item>
      </a-form-model>
    </a-modal>
  </div>
</template>

<script>
import { createIsolatedRequest } from '@/utils/helper/IsolatedRequestHelper'

export default {
  name: 'ConfigCenter',
  data () {
    return {
      token: '',
      account: '',
      skey: '',
      loginForm: { skey: '', user: '', pass: '', ckey: '' },
      loginLoading: false,
      activeTab: 'files',
      loading: false,
      uploading: false,
      uploadFile: null,
      uploadList: [],
      uploadSpaceId: undefined,
      uploadDesc: '',
      files: [],
      spaces: [],
      shares: [],
      requests: [],
      spaceForm: { name: '', description: '' },
      shareVisible: false,
      shareForm: { fileId: 0, expireTime: -1, maxDownloads: -1 },
      grantVisible: false,
      grantForm: { spaceId: 0, granteeUser: '', permission: 1, expireTime: -1 },
      fileColumns: [
        { title: 'ID', dataIndex: 'id', width: 70, align: 'center' },
        { title: '文件', dataIndex: 'fileName', scopedSlots: { customRender: 'fileName' } },
        { title: '所属空间', dataIndex: 'spaceName', width: 120 },
        { title: '上传者', dataIndex: 'ownerUser', width: 110 },
        { title: '大小', dataIndex: 'fileSize', width: 100, scopedSlots: { customRender: 'size' } },
        { title: '审核', dataIndex: 'auditStatus', width: 90, scopedSlots: { customRender: 'audit' } },
        { title: '上传时间', dataIndex: 'addTime', width: 160, scopedSlots: { customRender: 'time' } },
        { title: '操作', dataIndex: 'action', width: 230, align: 'center', scopedSlots: { customRender: 'action' } }
      ],
      spaceColumns: [
        { title: 'ID', dataIndex: 'id', width: 70, align: 'center' },
        { title: '空间名称', dataIndex: 'name' },
        { title: '创建者', dataIndex: 'ownerUser', width: 120 },
        { title: '说明', dataIndex: 'description' },
        { title: '创建时间', dataIndex: 'addTime', width: 160, scopedSlots: { customRender: 'time' } },
        { title: '操作', dataIndex: 'action', width: 180, align: 'center', scopedSlots: { customRender: 'action' } }
      ],
      shareColumns: [
        { title: 'ID', dataIndex: 'id', width: 70, align: 'center' },
        { title: '文件ID', dataIndex: 'file_id', width: 90 },
        { title: '链接', dataIndex: 'share_token', scopedSlots: { customRender: 'link' } },
        { title: '状态', dataIndex: 'status', width: 100, scopedSlots: { customRender: 'status' } },
        { title: '下载次数', dataIndex: 'download_count', width: 100 },
        { title: '创建时间', dataIndex: 'add_time', width: 160, scopedSlots: { customRender: 'time' } },
        { title: '操作', dataIndex: 'action', width: 150, align: 'center', scopedSlots: { customRender: 'action' } }
      ],
      requestColumns: [
        { title: 'ID', dataIndex: 'id', width: 70, align: 'center' },
        { title: '文件', dataIndex: 'orig_name' },
        { title: '状态', dataIndex: 'status', width: 100, scopedSlots: { customRender: 'status' } },
        { title: '备注', dataIndex: 'audit_remark', width: 180 },
        { title: '申请时间', dataIndex: 'add_time', width: 160, scopedSlots: { customRender: 'time' } },
        { title: '操作', dataIndex: 'action', width: 120, align: 'center', scopedSlots: { customRender: 'action' } }
      ]
    }
  },
  mounted () {
    const cached = sessionStorage.getItem('cloudSession')
    if (cached) {
      try {
        const info = JSON.parse(cached)
        if (info.token && info.expireTime > Math.floor(Date.now() / 1000)) {
          this.token = info.token
          this.account = info.user
          this.skey = info.skey
          this.loadCurrent()
        }
      } catch (e) {
        sessionStorage.removeItem('cloudSession')
      }
    }
    const skey = this.$route.query.skey
    if (skey) this.loginForm.skey = skey
  },
  methods: {
    headers () {
      return { token: this.token, skey: this.skey }
    },
    request (method, url, options) {
      return createIsolatedRequest(this.$http, '/myauth', () => this.headers())(method, url, options)
    },
    doLogin () {
      if (!this.loginForm.skey || !this.loginForm.user) {
        this.$message.warning('请填写软件标识和账号')
        return
      }
      if (!this.loginForm.pass && !this.loginForm.ckey) {
        this.$message.warning('密码和卡密至少填一项')
        return
      }
      this.loginLoading = true
      this.$http.post('/myauth/cloud/login', this.loginForm).then(res => {
        this.loginLoading = false
        if (res && res.success) {
          const result = res.result || {}
          this.token = result.token
          this.account = result.user
          this.skey = this.loginForm.skey
          sessionStorage.setItem('cloudSession', JSON.stringify({
            token: this.token, user: this.account, skey: this.skey, expireTime: result.expireTime
          }))
          this.$message.success('登录成功')
          this.loadCurrent()
        } else {
          this.$message.error((res && res.msg) || '登录失败')
        }
      }).catch(() => { this.loginLoading = false })
    },
    logout () {
      sessionStorage.removeItem('cloudSession')
      this.token = ''
      this.files = []
      this.spaces = []
      this.shares = []
      this.requests = []
    },
    loadCurrent () {
      if (this.activeTab === 'files') this.loadFiles()
      else if (this.activeTab === 'spaces') this.loadSpaces()
      else if (this.activeTab === 'shares') this.loadShares()
      else this.loadRequests()
    },
    loadFiles () {
      this.loading = true
      this.request('get', '/cloud/files').then(res => {
        this.loading = false
        if (res && res.success) this.files = res.result || []
        else this.handleError(res, '获取文件失败')
      }).catch(() => { this.loading = false })
      if (!this.spaces.length) this.loadSpaces()
    },
    loadSpaces () {
      this.request('get', '/cloud/spaces').then(res => {
        if (res && res.success) this.spaces = res.result || []
        else this.handleError(res, '获取空间失败')
      })
    },
    loadShares () {
      this.loading = true
      this.request('get', '/cloud/shares').then(res => {
        this.loading = false
        if (res && res.success) this.shares = res.result || []
        else this.handleError(res, '获取分享失败')
      }).catch(() => { this.loading = false })
    },
    loadRequests () {
      this.loading = true
      this.request('get', '/cloud/downloadRequests').then(res => {
        this.loading = false
        if (res && res.success) this.requests = res.result || []
        else this.handleError(res, '获取申请失败')
      }).catch(() => { this.loading = false })
    },
    beforeUpload (file) {
      this.uploadFile = file
      this.uploadList = [file]
      return false
    },
    doUpload () {
      const data = new FormData()
      data.append('file', this.uploadFile)
      data.append('spaceId', String(this.uploadSpaceId || 0))
      data.append('description', this.uploadDesc || '')
      this.uploading = true
      this.request('post', '/cloud/upload', { data, headers: Object.assign(this.headers(), { 'Content-Type': 'multipart/form-data' }) }).then(res => {
        this.uploading = false
        if (res && res.success) {
          this.$message.success(res.msg || '上传成功')
          this.uploadFile = null
          this.uploadList = []
          this.uploadDesc = ''
          this.loadFiles()
        } else {
          this.handleError(res, '上传失败')
        }
      }).catch(() => { this.uploading = false })
    },
    doDownload (row) {
      this.request('post', '/cloud/downloadTicket', { data: { fileId: row.id } }).then(res => {
        if (res && res.success) {
          const result = res.result || {}
          if (result.downloadUrl) {
            window.location.href = result.downloadUrl
          } else {
            this.$message.info(result.statusDesc || '申请已提交，请等待管理员审核')
            this.loadRequests()
          }
        } else {
          this.handleError(res, '申请下载失败')
        }
      })
    },
    deleteFile (row) {
      this.request('delete', '/cloud/file/' + row.id).then(res => {
        if (res && res.success) {
          this.$message.success('已删除')
          this.loadFiles()
        } else {
          this.handleError(res, '删除失败')
        }
      })
    },
    openShare (row) {
      this.shareForm = { fileId: row.id, expireTime: -1, maxDownloads: -1 }
      this.shareVisible = true
    },
    submitShare () {
      this.request('post', '/cloud/shares', { data: this.shareForm }).then(res => {
        if (res && res.success) {
          this.shareVisible = false
          this.$message.success('分享链接已创建')
          this.loadShares()
        } else {
          this.handleError(res, '创建分享失败')
        }
      })
    },
    disableShare (row) {
      const id = row.id
      this.request('post', '/cloud/shares/' + id + '/disable').then(res => {
        if (res && res.success) {
          this.$message.success('已停用')
          this.loadShares()
        } else {
          this.handleError(res, '操作失败')
        }
      })
    },
    createSpace () {
      if (!this.spaceForm.name) {
        this.$message.warning('请填写空间名称')
        return
      }
      this.request('post', '/cloud/spaces', { data: this.spaceForm }).then(res => {
        if (res && res.success) {
          this.$message.success('创建成功')
          this.spaceForm = { name: '', description: '' }
          this.loadSpaces()
        } else {
          this.handleError(res, '创建失败')
        }
      })
    },
    openGrant (row) {
      this.grantForm = { spaceId: row.id, granteeUser: '', permission: 1, expireTime: -1 }
      this.grantVisible = true
    },
    submitGrant () {
      if (!this.grantForm.granteeUser) {
        this.$message.warning('请填写成员账号')
        return
      }
      this.request('post', '/cloud/grants', { data: this.grantForm }).then(res => {
        if (res && res.success) {
          this.grantVisible = false
          this.$message.success('授权成功')
        } else {
          this.handleError(res, '授权失败')
        }
      })
    },
    viewSpace (row) {
      this.request('get', '/cloud/files', { params: { spaceId: row.id } }).then(res => {
        if (res && res.success) {
          this.activeTab = 'files'
          this.files = res.result || []
        } else {
          this.handleError(res, '获取文件失败')
        }
      })
    },
    copy (text) {
      if (!text) return
      const url = (location.origin || '') + '/myauth/cloud/s/' + text
      if (navigator.clipboard) {
        navigator.clipboard.writeText(url).then(() => this.$message.success('链接已复制'))
      } else {
        this.$message.info(url)
      }
    },
    handleError (res, fallback) {
      const msg = (res && res.msg) || fallback
      this.$message.error(msg)
      if (res && (res.code === 401 || res.code === 403)) this.logout()
    },
    sub (text, len) {
      const value = text || ''
      return value.length > len ? value.substring(0, len) + '…' : value
    },
    auditDesc (status) {
      if (status === 1) return '待审核'
      if (status === 2) return '已通过'
      if (status === 3) return '已拒绝'
      return '免审核'
    },
    shareStatus (status) {
      if (status === 2) return '待审核'
      if (status === 3 || status === 0) return '已失效'
      return '已启用'
    },
    formatTime (value) {
      if (!value) return ''
      return this.$moment(Number(value) * 1000).format('YYYY-MM-DD HH:mm:ss')
    },
    formatSize (value) {
      const size = Number(value || 0)
      if (size < 1024) return size + ' B'
      if (size < 1024 * 1024) return (size / 1024).toFixed(1) + ' KB'
      return (size / 1024 / 1024).toFixed(1) + ' MB'
    }
  }
}
</script>

<style scoped>
.cloud-page { max-width: 1180px; margin: 0 auto; padding: 24px 16px; }
.cloud-card { border-radius: 6px; }
.cloud-header { text-align: center; margin-bottom: 24px; }
.cloud-header h1 { font-size: 24px; margin-bottom: 8px; }
.cloud-header p { color: rgba(0, 0, 0, 0.45); }
.cloud-header-row { display: flex; justify-content: space-between; align-items: center; text-align: left; }
.cloud-tip { color: rgba(0, 0, 0, 0.45); font-size: 12px; }
</style>
