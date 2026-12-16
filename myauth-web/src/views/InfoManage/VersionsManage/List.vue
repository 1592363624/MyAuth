<template>
  <!-- <a-modal
    :title="this.title"
    width="960px"
    :visible="visible"
    @ok="()=>{this.visible=false}"
    @cancel="()=>{this.visible=false}"
  > -->
  <a-card :bordered="false">
    <div
      class="table-operator"
      style="margin-bottom:15px"
    >
      <a-button
        type="primary"
        icon="plus"
        @click="hanldleAdd(softId)"
      >新建</a-button>

      <a-button
        type="primary"
        icon="redo"
        @click="getDataList()"
      >刷新</a-button>

      <a-divider type="vertical" />

      <!-- 批量状态操作：多选后统一启用或停用 -->
      <a-button
        type="success"
        icon="check"
        :disabled="selectedRowKeys.length===0"
        @click="batchUpdVersionStatus(1)"
      >批量启用</a-button>
      <a-button
        type="danger"
        icon="stop"
        :disabled="selectedRowKeys.length===0"
        @click="batchUpdVersionStatus(0)"
      >批量停用</a-button>
      <span
        style="margin-left:8px;color:#999"
        v-if="selectedRowKeys.length>0"
      >已选择 {{ selectedRowKeys.length }} 项</span>
    </div>

    <div class="table-page-search-wrapper">
      <a-form layout="inline">
        <a-row :gutter="10">
          <a-col
            :md="4"
            :sm="24"
          >
            <a-form-model-item label="条件查询">
              <a-select
                v-model="queryParam.fromSoftId"
                allowClear
                showSearch
                :filterOption="filterOption"
                placeholder="所属软件"
                @change="softChange"
              >
                <a-select-option
                  v-for="item in softListEx"
                  :key="item.id"
                  :value="item.id"
                >{{ item.name }}</a-select-option>
              </a-select>
            </a-form-model-item>
          </a-col>
          <a-col
            :md="3"
            :sm="24"
          >
            <a-form-model-item>
              <a-input
                v-model="queryParam.ver"
                placeholder="版本号(精准)"
                @change="debounceSearch"
                @pressEnter="getDataList"
              />
            </a-form-model-item>
          </a-col>
          <a-col
            :md="3"
            :sm="24"
          >
            <a-form-model-item>
              <a-input
                v-model="queryParam.vkey"
                placeholder="版本key(精准)"
                @change="debounceSearch"
                @pressEnter="getDataList"
              />
            </a-form-model-item>
          </a-col>
          <a-col
            :md="3"
            :sm="24"
          >
            <a-form-model-item>
              <a-select
                v-model="queryParam.updType"
                allowClear
                placeholder="更新模式"
                @change="debounceSearch"
              >
                <a-select-option :key="1">强制</a-select-option>
                <a-select-option :key="0">可选</a-select-option>
              </a-select>
            </a-form-model-item>
          </a-col>
          <a-col
            :md="2"
            :sm="24"
          >
            <a-form-model-item>
              <a-select
                v-model="queryParam.status"
                allowClear
                placeholder="状态"
                @change="debounceSearch"
              >
                <a-select-option :key="1">正常</a-select-option>
                <a-select-option :key="0">停用</a-select-option>
              </a-select>
            </a-form-model-item>
          </a-col>

          <a-col
            :md="4"
            :sm="24"
          >
            <a-button
              type="primary"
              @click="getDataList"
            >查询</a-button>
            <a-button
              style="margin-left: 8px"
              @click="() => (queryParam = {})"
            >重置</a-button>
          </a-col>
        </a-row>
      </a-form>
    </div>

    <a-table
      ref="table"
      :columns="columns"
      :rowKey="row => row.id"
      :dataSource="data"
      :pagination="pagination"
      :loading="loading"
      :scroll="{ x: 1590 }"
      :rowSelection="{selectedRowKeys: selectedRowKeys, onChange: this.onSelectChange}"
      @change="handleTableChange"
      :bordered="true"
      size="small"
    >
      <span
        slot="status"
        slot-scope="text"
      >
        <a-tag
          color="#f50"
          v-if="text==0"
        >停用</a-tag>
        <a-tag
          color="#108ee9"
          v-else-if="text==1"
        >正常</a-tag>
        <a-tag
          color="#F4A460"
          v-else
        >未知</a-tag>
      </span>

      <span
        slot="updType"
        slot-scope="text"
      >
        <a-tag
          color="#f50"
          v-if="text==0"
        >可选</a-tag>
        <a-tag
          color="#108ee9"
          v-else-if="text==1"
        >强制</a-tag>
        <a-tag
          color="#F4A460"
          v-else
        >未知</a-tag>
      </span>

      <span
        slot="updTime"
        slot-scope="text"
      >
        {{ getFormatDate(text) }}
      </span>

      <a-tooltip
        slot="longText"
        slot-scope="text"
      >
        <span slot="title">
          {{ text }}
        </span>{{ getSubStr(text) }}
      </a-tooltip>

      <span
        slot="file"
        slot-scope="text, record"
      >
        <template v-if="record.fileName">
          <a-tooltip :title="record.fileName">
            <span>{{ record.fileName }}</span>
          </a-tooltip>
          <a-tag style="margin-left:4px">{{ formatFileSize(record.fileSize) }}</a-tag>
          <a-tag
            v-if="record.needLogin"
            color="orange"
          >需登录</a-tag>
          <a @click="copyDownloadUrl(record)">{{ record.needLogin ? '复制下载页' : '复制直链' }}</a>
        </template>
        <span
          v-else
          style="color:#999"
        >未上传</span>
      </span>

      <span
        slot="downloadStats"
        slot-scope="text, record"
      >
        <template v-if="record.fileName">
          <a-tooltip :title="'最近下载：' + (record.lastDownloadTime ? getFormatDate(record.lastDownloadTime) : '暂无')">
            <span>{{ record.downloadCount || 0 }} 次 / {{ record.uniqueIpCount || 0 }} IP</span>
          </a-tooltip>
        </template>
        <span
          v-else
          style="color:#999"
        >-</span>
      </span>

      <span
        slot="action"
        slot-scope="text, record"
      >
        <template>
          <a @click="handleEdit(record.fromSoftId, record.vkey)">编辑</a>
          <a-divider type="vertical" />
          <a-upload
            action="/noop"
            :showUploadList="false"
            :beforeUpload="file => handleBeforeUpload(file, record)"
          >
            <a>{{ record.fileName ? '替换包' : '上传包' }}</a>
          </a-upload>
          <template v-if="record.fileName">
            <a-divider type="vertical" />
            <a @click="handleDeleteFile(record)">删包</a>
          </template>
          <a-divider type="vertical" />
          <a @click="handleDelete(record.id)">删除</a>
        </template>
      </span>
    </a-table>

    <edit-form
      ref="editForm"
      :afterSubmit="getDataList"
      :behaviorType="behaviorType"
    ></edit-form>
  </a-card>
  <!-- </a-modal> -->
</template>

<script>
import EditForm from './EditForm'
import { listMixin } from '@/utils/listMixin'

const columns = [
  { title: '所属软件', align: 'center', sorter: true, dataIndex: 'fromSoftName', width: 140 },
  { title: '版本号', align: 'center', sorter: true, dataIndex: 'ver', width: 80 },
  { title: '版本key', align: 'center', sorter: true, dataIndex: 'vkey', width: 200 },
  { title: '更新时间', align: 'center', sorter: true, dataIndex: 'updTime', width: 160, scopedSlots: { customRender: 'updTime' } },
  { title: '更新模式', align: 'center', sorter: true, dataIndex: 'updType', width: 95, scopedSlots: { customRender: 'updType' } },
  { title: '状态', align: 'center', sorter: true, dataIndex: 'status', width: 75, scopedSlots: { customRender: 'status' } },
  { title: '更新日志', align: 'center', sorter: true, dataIndex: 'updLog', width: 200, scopedSlots: { customRender: 'longText' } },
  { title: '安装包', align: 'center', dataIndex: 'fileName', width: 260, scopedSlots: { customRender: 'file' } },
  { title: '下载统计', align: 'center', dataIndex: 'downloadCount', width: 100, scopedSlots: { customRender: 'downloadStats' } },
  { title: '操作', dataIndex: 'action', align: 'center', fixed: 'right', width: 220, className: 'table-action-col', scopedSlots: { customRender: 'action' } }
]

export default {
  mixins: [listMixin],
  components: {
    EditForm
  },
  mounted () {
    this.getSoftListEx()
  },
  data () {
    return {
      data: [],
      // 批量操作选中的版本 id 集合
      selectedRowKeys: [],
      pagination: {
        current: 1,
        pageSize: 10,
        showTotal: (total, range) => `总数:${total} 当前:${range[0]}-${range[1]}`
      },
      filters: {},
      sorter: { field: 'Id', order: 'descend' },
      sorter0: { field: 'Id', order: 'descend' },
      loading: false,
      columns,
      queryParam: { fromSoftId: 0 },
      visible: false,

      getSubStr: (str, length = 20) => {
        return str == null ? '' : str.length < 20 ? str : str.substr(0, length) + '…'
      },

      softListEx: [],

      softId: 0,
      title: '版本管理',
      behaviorType: 1
    }
  },
  methods: {
    openForm (softId, title) {
      if (!softId) {
        this.$message.error('缺少软件id')
        return
      }
      if (title) {
        this.title = title
      }
      this.visible = true
      this.softId = softId
      this.queryParam.fromSoftId = softId
      this.getDataList()
    },
    getFormatDate (nS) {
      return this.TimeHelper.getFormatDate(nS)
    },
    handleTableChange (pagination, filters, sorter) {
      this.pagination = { ...pagination }
      this.filters = { ...filters }
      this.sorter = { ...sorter.column ? sorter : this.sorter0 }
      this.getDataList()
    },
    softChange (value) {
      if (value) {
        // 记录当前选中的软件，使"新建"时默认带出该软件，同时仍可在弹窗内自由切换
        this.softId = value
        this.getDataList()
      }
    },
    // 表格行多选事件：更新选中的版本 id 集合
    onSelectChange (selectedRowKeys) {
      this.selectedRowKeys = selectedRowKeys
    },
    // 批量修改版本状态：status 1=启用 0=停用
    batchUpdVersionStatus (status) {
      if (this.selectedRowKeys.length === 0) {
        this.$message.warning('请先选择需要操作的版本')
        return
      }
      const actionText = status === 1 ? '启用' : '停用'
      const thisObj = this
      this.$confirm({
        title: `确认${actionText}选中的 ${this.selectedRowKeys.length} 个版本吗?`,
        onOk () {
          return new Promise((resolve, reject) => {
            // 注意：onOk 内部 this 不是组件实例，必须使用外层捕获的 thisObj 来读取选中项
            thisObj.submitBatchStatus(thisObj.selectedRowKeys, status, resolve, reject)
          }).catch(() => console.log('Oops errors!'))
        }
      })
    },
    submitBatchStatus (ids, status, resolve, reject) {
      this.$http.post('/myauth/web/batchUpdVersionStatus', { ids, status }).then(resJson => {
        resolve()
        if (resJson.success) {
          const result = resJson.result || {}
          const success = result.success != null ? result.success : ids.length
          const fail = result.fail != null ? result.fail : 0
          if (fail > 0) {
            this.$message.warning(`${resJson.msg}：成功 ${success} 条，失败 ${fail} 条`)
          } else {
            this.$message.success(`${resJson.msg}：成功 ${success} 条`)
          }
          this.getDataList()
        } else {
          this.$message.error(resJson.msg)
        }
      })
    },
    getDataList () {
      this.selectedRowKeys = []
      this.loading = true
      this.$http
        .post('/myauth/web/getVersionList', {
          pageIndex: this.pagination.current,
          pageSize: this.pagination.pageSize,
          orders: [{
            column: this.sorter.order ? this.sorter.field || 'id' : null,
            asc: this.sorter.order == 'ascend' ? true : this.sorter.order == 'descend' ? false : null
          }],
          // ...this.filters
          ...this.queryParam
        })
        .then(resJson => {
          this.loading = false
          if (resJson.success) {
            const result = resJson.result
            if (result.records) {
              this.data = result.records
            }
            const pagination = { ...this.pagination }
            pagination.total = result.total
            this.pagination = pagination
          } else {
            this.$message.error(resJson.msg)
          }
        })
    },
    hanldleAdd (softId) {
      this.behaviorType = 1
      this.$refs.editForm.openForm(softId, null, '新增版本')
    },
    handleEdit (softId, vkey) {
      this.behaviorType = 2
      this.$refs.editForm.openForm(softId, vkey, '编辑版本')
    },
    handleDelete (id) {
      const thisObj = this
      this.$confirm({
        title: '确认删除吗?',
        onOk () {
          return new Promise((resolve, reject) => {
            thisObj.submitDelete(id, resolve, reject)
          }).catch(() => console.log('Oops errors!'))
        }
      })
    },
    handleBeforeUpload (file, record) {
      this.uploadPackage(file, record)
      return false
    },
    uploadPackage (file, record) {
      if (!file || file.size === 0) {
        this.$message.warning('文件为空或大小为 0')
        return
      }
      const formData = new FormData()
      formData.append('file', file)
      formData.append('versionId', record.id)
      const hide = this.$message.loading('安装包上传中...', 0)
      this.$http.post('/myauth/file/uploadVersionFile', formData, { timeout: 0 }).then(resJson => {
        hide()
        if (resJson && resJson.success) {
          this.$message.success(resJson.msg || '上传成功')
          this.getDataList()
        } else {
          this.$message.error((resJson && (resJson.msg || resJson.Msg)) || '上传失败')
        }
      }).catch(err => {
        hide()
        this.$message.error('上传失败：' + (err && err.message ? err.message : '网络异常'))
      })
    },
    handleDeleteFile (record) {
      const thisObj = this
      this.$confirm({
        title: '确认删除该版本的安装包吗?',
        onOk () {
          return thisObj.$http.post('/myauth/file/delVersionFile', { versionId: record.id }).then(resJson => {
            if (resJson && resJson.success) {
              thisObj.$message.success(resJson.msg || '删除成功')
              thisObj.getDataList()
            } else {
              thisObj.$message.error((resJson && (resJson.msg || resJson.Msg)) || '删除失败')
            }
          })
        }
      })
    },
    copyDownloadUrl (record) {
      // 公开软件复制安装包直链；需登录软件复制公开下载页链接（用户到页面选择软件登录后下载）
      let url = record.needLogin ? record.downloadPageUrl : record.downloadUrl
      if (!url) {
        return
      }
      if (!/^https?:\/\//i.test(url)) {
        url = window.location.origin + (url.startsWith('/') ? url : '/' + url)
      }
      const done = () => this.$message.success('已复制直链：' + url)
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(url).then(done).catch(() => this.fallbackCopy(url, done))
      } else {
        this.fallbackCopy(url, done)
      }
    },
    fallbackCopy (text, done) {
      const textarea = document.createElement('textarea')
      textarea.value = text
      textarea.style.position = 'fixed'
      textarea.style.opacity = '0'
      document.body.appendChild(textarea)
      textarea.select()
      try {
        document.execCommand('copy')
        done()
      } catch (e) {
        this.$message.warning('复制失败，请手动复制：' + text)
      }
      document.body.removeChild(textarea)
    },
    formatFileSize (bytes) {
      const size = Number(bytes || 0)
      if (size < 1024) {
        return size + ' B'
      }
      if (size < 1024 * 1024) {
        return (size / 1024).toFixed(1) + ' KB'
      }
      if (size < 1024 * 1024 * 1024) {
        return (size / 1024 / 1024).toFixed(1) + ' MB'
      }
      return (size / 1024 / 1024 / 1024).toFixed(2) + ' GB'
    },
    submitDelete (id, resolve, reject) {
      this.$http.post('/myauth/web/delVersion', { id }).then(resJson => {
        resolve()

        if (resJson.success) {
          this.$message.success(resJson.msg)

          this.getDataList()
        } else {
          this.$message.error(resJson.msg)
        }
      })
    },
    getSoftListEx (name = '') {
      this.$http.post('/myauth/web/getSoftListEx', { name }).then(resJson => {
        if (resJson.success) {
          this.softListEx = resJson.result
          if (resJson.result.length > 0) {
            this.softId = resJson.result[0].id
            this.queryParam.fromSoftId = resJson.result[0].id
            this.getDataList()
          }
        } else {
          this.$message.error(resJson.msg)
          console.error(resJson)
        }
      })
    },
    filterOption (input, option) {
      return (
        option.componentOptions.children[0].text.toLowerCase().indexOf(input.toLowerCase()) >= 0
      )
    }
  }
}
</script>
