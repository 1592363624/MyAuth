<template>
  <a-card :bordered="false">
    <div class="table-operator" style="margin-bottom:15px">
      <a-button type="primary" icon="reload" @click="loadAll">刷新</a-button>
    </div>

    <a-row :gutter="12" style="margin-bottom:16px">
      <a-col :span="4" v-for="item in overviewCards" :key="item.key">
        <a-card size="small">
          <div class="cloud-stat-title">{{ item.title }}</div>
          <div class="cloud-stat-value">{{ item.value }}</div>
        </a-card>
      </a-col>
    </a-row>

    <a-tabs v-model="activeTab" @change="loadCurrent">
      <a-tab-pane key="upload" tab="上传审核">
        <a-table
          :columns="auditColumns"
          :rowKey="row => row.id"
          :dataSource="uploadRows"
          :pagination="false"
          :loading="loading"
          size="small"
          bordered
        >
          <span slot="fileName" slot-scope="text, row">
            <a-tooltip><span slot="title">{{ row.fileName }}</span>{{ sub(row.fileName, 24) }}</a-tooltip>
          </span>
          <span slot="softName" slot-scope="text, row">{{ row.softName || ('软件ID:' + row.softId) }}</span>
          <span slot="time" slot-scope="text">{{ formatTime(text) }}</span>
          <span slot="action" slot-scope="text, row">
            <a-button type="primary" size="small" @click="openAudit('upload', row, true)">通过</a-button>
            <a-button size="small" style="margin-left:6px" @click="openAudit('upload', row, false)">拒绝</a-button>
          </span>
        </a-table>
      </a-tab-pane>
      <a-tab-pane key="download" tab="下载审核">
        <a-table
          :columns="downloadColumns"
          :rowKey="row => row.id"
          :dataSource="downloadRows"
          :pagination="false"
          :loading="loading"
          size="small"
          bordered
        >
          <span slot="fileName" slot-scope="text, row">
            <a-tooltip><span slot="title">{{ row.fileName }}</span>{{ sub(row.fileName, 24) }}</a-tooltip>
          </span>
          <span slot="time" slot-scope="text">{{ formatTime(text) }}</span>
          <span slot="action" slot-scope="text, row">
            <a-button type="primary" size="small" @click="openAudit('download', row, true, row.source)">通过</a-button>
            <a-button size="small" style="margin-left:6px" @click="openAudit('download', row, false, row.source)">拒绝</a-button>
          </span>
        </a-table>
      </a-tab-pane>
      <a-tab-pane key="files" tab="文件管理">
        <a-form layout="inline" style="margin-bottom:12px">
          <a-form-item><a-input v-model="query.user" placeholder="上传账号" allowClear /></a-form-item>
          <a-form-item>
            <a-select v-model="query.auditStatus" placeholder="审核状态" allowClear style="width:140px">
              <a-select-option :value="1">待审核</a-select-option>
              <a-select-option :value="2">已通过</a-select-option>
              <a-select-option :value="3">已拒绝</a-select-option>
            </a-select>
          </a-form-item>
          <a-form-item><a-button type="primary" @click="loadFiles">查询</a-button></a-form-item>
        </a-form>
        <a-table
          :columns="fileColumns"
          :rowKey="row => row.id"
          :dataSource="fileRows"
          :pagination="false"
          :loading="loading"
          size="small"
          bordered
        >
          <span slot="size" slot-scope="text">{{ formatSize(text) }}</span>
          <span slot="time" slot-scope="text">{{ formatTime(text) }}</span>
          <span slot="audit" slot-scope="text">{{ auditDesc(text) }}</span>
          <span slot="action" slot-scope="text, row">
            <a-popconfirm title="删除后分享链接将同步失效，确认删除？" @confirm="deleteFile(row)">
              <a-button type="danger" size="small">删除</a-button>
            </a-popconfirm>
          </span>
        </a-table>
      </a-tab-pane>
    </a-tabs>

    <a-modal
      title="审核确认"
      :visible="auditVisible"
      :confirmLoading="auditLoading"
      @ok="submitAudit"
      @cancel="auditVisible = false"
    >
      <p>{{ auditTarget.approve ? '确认通过该申请？' : '确认拒绝该申请？' }}</p>
      <a-input v-model="auditTarget.remark" placeholder="审核备注（选填）" />
    </a-modal>
  </a-card>
</template>

<script>
export default {
  data () {
    return {
      activeTab: 'upload',
      loading: false,
      overview: {},
      uploadRows: [],
      downloadRows: [],
      fileRows: [],
      query: { user: '', auditStatus: undefined },
      auditVisible: false,
      auditLoading: false,
      auditTarget: { type: 'upload', id: 0, approve: true, remark: '' },
      auditColumns: [
        { title: 'ID', dataIndex: 'id', width: 70, align: 'center' },
        { title: '软件', dataIndex: 'softName', scopedSlots: { customRender: 'softName' }, width: 140 },
        { title: '账号', dataIndex: 'userAccount', width: 120 },
        { title: '文件', dataIndex: 'fileName', scopedSlots: { customRender: 'fileName' } },
        { title: '空间', dataIndex: 'spaceName', width: 120 },
        { title: '提交时间', dataIndex: 'addTime', width: 160, scopedSlots: { customRender: 'time' } },
        { title: '操作', dataIndex: 'action', width: 150, align: 'center', scopedSlots: { customRender: 'action' } }
      ],
      downloadColumns: [
        { title: 'ID', dataIndex: 'id', width: 70, align: 'center' },
        { title: '类型', dataIndex: 'source', width: 90, align: 'center' },
        { title: '软件', dataIndex: 'softName', width: 140 },
        { title: '申请账号', dataIndex: 'userAccount', width: 120 },
        { title: '文件', dataIndex: 'fileName', scopedSlots: { customRender: 'fileName' } },
        { title: '提交时间', dataIndex: 'addTime', width: 160, scopedSlots: { customRender: 'time' } },
        { title: '操作', dataIndex: 'action', width: 150, align: 'center', scopedSlots: { customRender: 'action' } }
      ],
      fileColumns: [
        { title: 'ID', dataIndex: 'id', width: 70, align: 'center' },
        { title: '软件', dataIndex: 'softName', width: 130 },
        { title: '上传者', dataIndex: 'ownerUser', width: 120 },
        { title: '文件名', dataIndex: 'origName' },
        { title: '大小', dataIndex: 'fileSize', width: 100, scopedSlots: { customRender: 'size' } },
        { title: '审核', dataIndex: 'auditStatus', width: 100, scopedSlots: { customRender: 'audit' } },
        { title: '时间', dataIndex: 'addTime', width: 160, scopedSlots: { customRender: 'time' } },
        { title: '操作', dataIndex: 'action', width: 90, align: 'center', scopedSlots: { customRender: 'action' } }
      ]
    }
  },
  computed: {
    overviewCards () {
      return [
        { key: 'upload', title: '待审上传', value: this.overview.pendingUpload || 0 },
        { key: 'download', title: '待审下载', value: this.overview.pendingDownload || 0 },
        { key: 'files', title: '配置文件', value: this.overview.totalFiles || 0 },
        { key: 'shares', title: '有效分享', value: this.overview.totalShares || 0 },
        { key: 'today', title: '今日下载', value: this.overview.todayDownloads || 0 }
      ]
    }
  },
  mounted () {
    this.loadAll()
  },
  methods: {
    loadAll () {
      this.$http.get('/myauth/web/cloud/overview').then(res => {
        if (res && res.success) this.overview = res.result || {}
      })
      this.loadCurrent()
    },
    loadCurrent () {
      if (this.activeTab === 'files') {
        this.loadFiles()
      } else {
        this.loadAudits(this.activeTab)
      }
    },
    loadAudits (type) {
      this.loading = true
      this.$http.get('/myauth/web/cloud/audits', { params: { type } }).then(res => {
        this.loading = false
        if (res && res.success) {
          if (type === 'upload') this.uploadRows = res.result || []
          else this.downloadRows = res.result || []
        } else {
          this.$message.error((res && res.msg) || '获取审核列表失败')
        }
      }).catch(() => { this.loading = false })
    },
    loadFiles () {
      this.loading = true
      this.$http.get('/myauth/web/cloud/files', { params: {
        user: this.query.user || undefined,
        auditStatus: this.query.auditStatus
      } }).then(res => {
        this.loading = false
        if (res && res.success) this.fileRows = res.result || []
        else this.$message.error((res && res.msg) || '获取文件列表失败')
      }).catch(() => { this.loading = false })
    },
    openAudit (type, row, approve, source) {
      this.auditTarget = { type, id: row.id, approve, remark: '', source: source || 'request' }
      this.auditVisible = true
    },
    submitAudit () {
      this.auditLoading = true
      this.$http.post('/myauth/web/cloud/audit', this.auditTarget).then(res => {
        this.auditLoading = false
        this.auditVisible = false
        if (res && res.success) {
          this.$message.success(res.msg || '审核完成')
          this.loadAll()
        } else {
          this.$message.error((res && res.msg) || '审核失败')
        }
      }).catch(() => { this.auditLoading = false })
    },
    deleteFile (row) {
      this.$http.delete('/myauth/web/cloud/file/' + row.id).then(res => {
        if (res && res.success) {
          this.$message.success('已删除')
          this.loadAll()
        } else {
          this.$message.error((res && res.msg) || '删除失败')
        }
      })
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
.cloud-stat-title { color: rgba(0, 0, 0, 0.45); font-size: 12px; }
.cloud-stat-value { font-size: 22px; font-weight: 600; margin-top: 4px; }
</style>
