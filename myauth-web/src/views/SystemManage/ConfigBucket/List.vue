<template>
  <a-card :bordered="false">
    <div class="table-operator" style="margin-bottom:15px">
      <a-button v-if="isSuperAdmin" type="primary" icon="plus" @click="openCreate">新建配置桶</a-button>
      <a-button icon="redo" :style="{ marginLeft: isSuperAdmin ? '8px' : '0' }" @click="getDataList">刷新</a-button>
      <span style="margin-left:12px;color:#8c8c8c" v-if="isSuperAdmin">管理员创建配置桶并分配给账号，成员按权限编辑内容，软件通过公开 Key 读取或读写</span>
      <span style="margin-left:12px;color:#8c8c8c" v-else>仅展示分配给你的配置桶，按成员权限查看或编辑</span>
    </div>

    <div class="table-page-search-wrapper">
      <a-form layout="inline">
        <a-row :gutter="10">
          <a-col :md="4" :sm="24">
            <a-form-model-item>
              <a-input v-model="query.name" placeholder="桶名称" allowClear @pressEnter="getDataList" />
            </a-form-model-item>
          </a-col>
          <a-col :md="3" :sm="24">
            <a-form-model-item>
              <a-select v-model="query.status" allowClear placeholder="状态" style="width:140px">
                <a-select-option :value="1">正常</a-select-option>
                <a-select-option :value="0">停用</a-select-option>
              </a-select>
            </a-form-model-item>
          </a-col>
          <a-col :md="4" :sm="24">
            <a-button type="primary" @click="getDataList">查询</a-button>
            <a-button style="margin-left:8px" @click="resetQuery">重置</a-button>
          </a-col>
        </a-row>
      </a-form>
    </div>

    <a-table
      :columns="columns"
      :rowKey="row => row.id"
      :dataSource="data"
      :pagination="pagination"
      :loading="loading"
      @change="handleTableChange"
      :bordered="true"
      size="small"
    >
      <span slot="contentType" slot-scope="text">{{ text === 'json' ? 'JSON' : '文本' }}</span>
      <span slot="status" slot-scope="text">
        <a-tag v-if="text === 1" color="green">正常</a-tag>
        <a-tag v-else color="red">停用</a-tag>
      </span>
      <span slot="time" slot-scope="text">{{ formatTime(text) }}</span>
      <span slot="action" slot-scope="text, row">
        <a @click="openDetail(row)">管理</a>
        <template v-if="isSuperAdmin">
          <a-divider type="vertical" />
          <a @click="openEdit(row)">编辑</a>
          <a-divider type="vertical" />
          <a-popconfirm title="删除桶会同时移除成员和 Key，确认？" @confirm="deleteBucket(row)">
            <a>删除</a>
          </a-popconfirm>
        </template>
      </span>
    </a-table>

    <!-- 新建 / 编辑 -->
    <a-modal
      :title="editForm.id ? '编辑配置桶' : '新建配置桶'"
      :visible="editVisible"
      width="720px"
      :confirmLoading="editLoading"
      @ok="submitBucket"
      @cancel="editVisible = false"
    >
      <a-form-model :model="editForm" :label-col="{span:4}" :wrapper-col="{span:19}">
        <a-form-model-item label="名称"><a-input v-model="editForm.name" placeholder="如：客服回复配置" /></a-form-model-item>
        <a-form-model-item label="类型">
          <a-select v-model="editForm.contentType" style="width:180px">
            <a-select-option value="json">JSON</a-select-option>
            <a-select-option value="text">纯文本</a-select-option>
          </a-select>
        </a-form-model-item>
        <a-form-model-item label="说明"><a-input v-model="editForm.description" placeholder="选填" /></a-form-model-item>
        <a-form-model-item label="状态" v-if="editForm.id">
          <a-select v-model="editForm.status" style="width:180px">
            <a-select-option :value="1">正常</a-select-option>
            <a-select-option :value="0">停用</a-select-option>
          </a-select>
        </a-form-model-item>
        <a-form-model-item label="内容">
          <a-textarea v-model="editForm.content" :rows="12" placeholder="JSON 或文本内容，创建后成员也可编辑" />
        </a-form-model-item>
      </a-form-model>
    </a-modal>

    <!-- 管理抽屉 -->
    <a-drawer
      :title="'管理配置桶：' + (detail.id ? detail.name : '')"
      :width="900"
      :visible="detailVisible"
      @close="detailVisible = false"
    >
      <a-tabs v-model="detailTab" @change="loadDetailTab">
        <a-tab-pane key="content" tab="配置内容">
          <a-alert v-if="detailPermission === 1" type="info" show-icon message="你对该配置桶只有只读权限" style="margin-bottom:10px" />
          <a-textarea v-model="detail.content" :rows="16" :disabled="!canEditContent" />
          <a-button v-if="canEditContent" type="primary" style="margin-top:12px" :loading="detailLoading" @click="saveDetailContent">保存内容</a-button>
        </a-tab-pane>
        <a-tab-pane key="members" tab="成员分配">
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
              <template v-if="canManage">
                <a-popconfirm v-if="row.status === 1" title="确认移除？" @confirm="removeMember(row)"><a>移除</a></a-popconfirm>
                <span v-else>-</span>
              </template>
              <span v-else>-</span>
            </span>
          </a-table>
          <template v-if="canManage">
            <a-divider orientation="left">添加成员</a-divider>
            <a-form layout="inline">
              <a-form-item>
                <a-select v-model="memberForm.accountType" style="width:130px" @change="onAccountTypeChange">
                  <a-select-option value="site">网站账号</a-select-option>
                  <a-select-option value="admin">管理员账号</a-select-option>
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
                  style="width:260px"
                  @search="onCandidateSearch"
                  @change="onAccountChange"
                >
                  <a-select-option v-for="item in candidateOptions" :key="candidateKey(item)" :value="candidateKey(item)">
                    {{ candidateLabel(item) }}
                  </a-select-option>
                </a-select>
              </a-form-item>
              <a-form-item v-if="memberForm.accountType === 'soft'">
                <a-input v-model="memberForm.userAccount" readonly placeholder="选择账号后自动填充" style="width:150px" />
              </a-form-item>
              <a-form-item>
                <a-select v-model="memberForm.permission" style="width:130px">
                  <a-select-option :value="1">只读</a-select-option>
                  <a-select-option :value="2">可编辑</a-select-option>
                  <a-select-option :value="3">可管理</a-select-option>
                </a-select>
              </a-form-item>
              <a-form-item><a-button type="primary" @click="addMember">添加</a-button></a-form-item>
            </a-form>
          </template>
        </a-tab-pane>
        <a-tab-pane key="keys" tab="配置 Key">
          <a-form v-if="canManage" layout="inline" style="margin-bottom:12px">
            <a-form-item><a-input v-model="keyForm.name" placeholder="备注名称" style="width:200px" /></a-form-item>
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
            <span slot="action" slot-scope="text, row">
              <a-button type="link" size="small" :disabled="row.status !== 1" @click="copy(row.config_key)">复制 Key</a-button>
              <a-button type="link" size="small" :disabled="row.status !== 1" @click="copy(readUrl(row.config_key))">复制读取地址</a-button>
              <a-button v-if="row.can_write === 1" type="link" size="small" :disabled="row.status !== 1" @click="copy(writeUrl(row.config_key))">复制写入地址</a-button>
              <a-popconfirm v-if="row.status === 1 && canManage" title="确认撤销？" @confirm="revokeKey(row)">
                <a-button type="danger" size="small">撤销</a-button>
              </a-popconfirm>
              <a-tag v-else-if="row.status !== 1" color="red">已撤销</a-tag>
              <a-tag v-else color="green">有效</a-tag>
            </span>
          </a-table>
          <pre class="bucket-code">GET  /myauth/bucket/public?key=你的Key
POST /myauth/bucket/public/content?key=你的Key   （仅读写 Key）
Body: {"content": "..."} 或 {"content": { ...JSON... }}</pre>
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
    </a-drawer>
  </a-card>
</template>

<script>
const columns = [
  { title: 'ID', dataIndex: 'id', width: 70, align: 'center', sorter: true },
  { title: '名称', dataIndex: 'name', width: 200 },
  { title: '类型', dataIndex: 'content_type', width: 90, scopedSlots: { customRender: 'contentType' } },
  { title: '说明', dataIndex: 'description' },
  { title: '内容长度', dataIndex: 'content_length', width: 100, align: 'center' },
  { title: '创建者', dataIndex: 'created_by', width: 120 },
  { title: '状态', dataIndex: 'status', width: 90, scopedSlots: { customRender: 'status' } },
  { title: '更新时间', dataIndex: 'upd_time', width: 150, scopedSlots: { customRender: 'time' } },
  { title: '操作', dataIndex: 'action', width: 170, align: 'center', scopedSlots: { customRender: 'action' } }
]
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
  name: 'ConfigBucketManage',
  data () {
    return {
      isSuperAdmin: false,
      data: [],
      columns,
      memberColumns,
      keyColumns,
      logColumns,
      loading: false,
      query: { name: '', status: undefined },
      pagination: { current: 1, pageSize: 10, showTotal: (total, range) => `总数:${total} 当前:${range[0]}-${range[1]}` },
      editVisible: false,
      editLoading: false,
      editForm: { id: 0, name: '', contentType: 'json', description: '', content: '', status: 1 },
      detailVisible: false,
      detailTab: 'content',
      detailLoading: false,
      detail: {},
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
      keyForm: { name: '', expireTime: -1, permission: 1 }
    }
  },
  computed: {
    detailPermission () {
      if (this.isSuperAdmin) return 3
      return Number((this.detail && this.detail.myPermission) || 0)
    },
    canEditContent () {
      return this.detailPermission >= 2
    },
    canManage () {
      return this.detailPermission >= 3
    },
    candidateOptions () {
      const list = this.candidates
      const selected = this.selectedCandidate
      if (!selected) return list
      const selectedKey = this.candidateKey(selected)
      return list.some(item => this.candidateKey(item) === selectedKey) ? list : [selected].concat(list)
    }
  },
  mounted () {
    this.getDataList()
  },
  beforeDestroy () {
    if (this.candidateSearchTimer) clearTimeout(this.candidateSearchTimer)
  },
  methods: {
    post (url, data) {
      return this.$http.post('/myauth/web/bucket/' + url, data)
    },
    getDataList () {
      this.loading = true
      this.post('list', {
        pageIndex: this.pagination.current,
        pageSize: this.pagination.pageSize,
        name: this.query.name || '',
        status: this.query.status
      }).then(res => {
        this.loading = false
        if (res && res.success) {
          const result = res.result || {}
          this.isSuperAdmin = !!result.superAdmin
          this.data = result.records || []
          this.pagination = Object.assign({}, this.pagination, { total: result.total || 0 })
        } else {
          this.$message.error((res && res.msg) || '获取列表失败')
        }
      }).catch(() => { this.loading = false })
    },
    handleTableChange (pagination) {
      this.pagination = Object.assign({}, this.pagination, { current: pagination.current, pageSize: pagination.pageSize })
      this.getDataList()
    },
    resetQuery () {
      this.query = { name: '', status: undefined }
      this.pagination.current = 1
      this.getDataList()
    },
    openCreate () {
      this.editForm = { id: 0, name: '', contentType: 'json', description: '', content: '', status: 1 }
      this.editVisible = true
    },
    openEdit (row) {
      this.post('get', { id: row.id }).then(res => {
        if (res && res.success) {
          this.editForm = Object.assign({}, res.result)
          this.editVisible = true
        } else {
          this.$message.error((res && res.msg) || '获取详情失败')
        }
      })
    },
    submitBucket () {
      if (!this.editForm.name) {
        this.$message.warning('请填写名称')
        return
      }
      this.editLoading = true
      const url = this.editForm.id ? 'update' : 'create'
      this.post(url, this.editForm).then(res => {
        this.editLoading = false
        if (res && res.success) {
          this.$message.success(res.msg || '保存成功')
          this.editVisible = false
          this.getDataList()
        } else {
          this.$message.error((res && res.msg) || '保存失败')
        }
      }).catch(() => { this.editLoading = false })
    },
    deleteBucket (row) {
      this.post('del', { id: row.id }).then(res => {
        if (res && res.success) {
          this.$message.success('已删除')
          this.getDataList()
        } else {
          this.$message.error((res && res.msg) || '删除失败')
        }
      })
    },
    openDetail (row) {
      this.post('get', { id: row.id }).then(res => {
        if (res && res.success) {
          this.detail = res.result
          this.detailTab = 'content'
          this.detailVisible = true
          this.memberForm.accountKey = undefined
          this.memberForm.siteUserId = 0
          this.memberForm.fromSoftId = 0
          this.memberForm.userAccount = ''
          this.selectedCandidate = null
          this.candidateKeyword = ''
          this.candidates = []
          if (this.candidateSearchTimer) {
            clearTimeout(this.candidateSearchTimer)
            this.candidateSearchTimer = null
          }
          this.loadDetailTab()
        }
      })
    },
    loadDetailTab () {
      if (!this.detail.id) return
      if (this.detailTab === 'members') {
        this.loadMembers()
        if (this.canManage) this.loadCandidates('')
      } else if (this.detailTab === 'keys') {
        this.loadKeys()
      } else if (this.detailTab === 'logs') {
        this.post('logs', { bucketId: this.detail.id }).then(res => {
          if (res && res.success) this.logs = res.result || []
        })
      }
    },
    saveDetailContent () {
      this.detailLoading = true
      this.post('update', {
        id: this.detail.id,
        content: this.detail.content,
        contentType: this.detail.content_type
      }).then(res => {
        this.detailLoading = false
        if (res && res.success) {
          this.$message.success('保存成功')
          this.getDataList()
        } else {
          this.$message.error((res && res.msg) || '保存失败')
        }
      }).catch(() => { this.detailLoading = false })
    },
    loadMembers () {
      this.post('members', { bucketId: this.detail.id }).then(res => {
        if (res && res.success) this.members = res.result || []
      })
    },
    loadCandidates (keyword) {
      if (keyword !== undefined) this.candidateKeyword = keyword
      const seq = ++this.candidateSeq
      this.candidateLoading = true
      this.post('accounts', {
        bucketId: this.detail.id,
        type: this.memberForm.accountType,
        keyword: this.candidateKeyword || '',
        limit: 50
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
    onAccountChange (value) {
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
        bucketId: this.detail.id,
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
      this.post('member/add', body).then(res => {
        if (res && res.success) {
          this.$message.success('添加成功')
          this.memberForm.accountKey = undefined
          this.memberForm.siteUserId = 0
          this.memberForm.fromSoftId = 0
          this.memberForm.userAccount = ''
          this.selectedCandidate = null
          this.loadMembers()
        } else {
          this.$message.error((res && res.msg) || '添加失败')
        }
      })
    },
    removeMember (row) {
      this.post('member/del', { bucketId: this.detail.id, memberId: row.id }).then(res => {
        if (res && res.success) {
          this.$message.success('已移除')
          this.loadMembers()
        } else {
          this.$message.error((res && res.msg) || '移除失败')
        }
      })
    },
    loadKeys () {
      this.post('keys', { bucketId: this.detail.id }).then(res => {
        if (res && res.success) this.keys = res.result || []
      })
    },
    createKey () {
      this.post('key/create', {
        bucketId: this.detail.id,
        name: this.keyForm.name,
        expireTime: this.keyForm.expireTime,
        permission: this.keyForm.permission
      }).then(res => {
        if (res && res.success) {
          this.$message.success('配置 Key 已创建')
          this.copy(res.result.configKey)
          this.loadKeys()
        } else {
          this.$message.error((res && res.msg) || '创建失败')
        }
      })
    },
    revokeKey (row) {
      this.post('key/revoke', { bucketId: this.detail.id, keyId: row.id }).then(res => {
        if (res && res.success) {
          this.$message.success('已撤销')
          this.loadKeys()
        } else {
          this.$message.error((res && res.msg) || '撤销失败')
        }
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
.bucket-code { background: #f6f8fa; border: 1px solid #e8e8e8; border-radius: 4px; padding: 10px; margin-top: 12px; white-space: pre-wrap; }
</style>
