<template>
  <div>
    <!-- 用户画像核心指标，风格参考总览卡片 -->
    <a-row
      :gutter="12"
      class="kpi-row"
    >
      <a-col
        v-for="card in kpiCards"
        :key="card.title"
        :xs="24"
        :sm="12"
        :md="8"
        :xl="6"
      >
        <div class="kpi-card">
          <div class="kpi-title">{{ card.title }}</div>
          <div
            class="kpi-value"
            :style="{ color: card.color }"
          >{{ card.value }}</div>
          <div class="kpi-sub">{{ card.sub }}</div>
        </div>
      </a-col>
    </a-row>

    <a-card :bordered="false">
      <div
        class="table-operator"
        style="margin-bottom:15px"
      >
        <a-button
          type="primary"
          icon="redo"
          @click="init()"
        >刷新</a-button>
      </div>

      <!-- 所有软件统计数据概览列表 -->
      <a-card :bordered="true" style="margin-bottom:10px">
        <div slot="title">所有软件数据概览</div>
        <a-table
          :columns="softStatisColumns"
          :rowKey="row => row.id"
          :dataSource="softStatisData"
          :loading="softStatisLoading"
          :pagination="false"
          :scroll="{ x: 830 }"
          :bordered="true"
          size="small"
        >
          <span
            slot="softName"
            slot-scope="text, record"
          >
            <a-tag color="#108ee9">{{ text }}</a-tag>
            <span style="color:#999;margin-left:6px">ID:{{ record.id }}</span>
          </span>
          <span
            slot="onlineDuration"
            slot-scope="text"
          >{{ formatDuration(text) }}</span>
        </a-table>
      </a-card>

      <a-row :gutter="10">
        <a-col
          :md="12"
          :sm="24"
        >
          <a-table
            ref="table"
            :columns="columns"
            :rowKey="row => row.id"
            :dataSource="data"
            :pagination="pagination"
            :loading="loading"
            :scroll="{ x: 395 }"
            @change="handleTableChange"
            :bordered="true"
            size="small"
          >
            <template slot="title">
              数据排行
            </template>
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

            <a-tooltip
              slot="longText"
              slot-scope="text"
            >
              <span slot="title">
                {{ text }}
              </span>{{ getSubStr(text) }}
            </a-tooltip>

            <span
              slot="time"
              slot-scope="text"
            >
              {{ getFormatDate(text) }}
            </span>

          </a-table>
        </a-col>
        <a-col
          :md="12"
          :sm="24"
        >
          <a-table
            ref="table2"
            :columns="columns2"
            :rowKey="row => row.id"
            :dataSource="data2"
            :pagination="pagination2"
            :loading="loading2"
            :scroll="{ x: 350 }"
            @change="handleTableChange2"
            :bordered="true"
            size="small"
          >
            <template slot="title">
              设备排行
            </template>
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

            <a-tooltip
              slot="longText"
              slot-scope="text"
            >
              <span slot="title">
                {{ text }}
              </span>{{ getSubStr(text) }}
            </a-tooltip>

            <span
              slot="time"
              slot-scope="text"
            >
              {{ getFormatDate(text) }}
            </span>

          </a-table>
        </a-col>
      </a-row>

    </a-card>
    <div>
      <a-row
        :gutter="20"
        style="margin-top:20px"
      >
        <a-col
          :md="12"
          :sm="24"
        >
          <a-spin :spinning="spinning1">
            <a-card>
              <div
                id="userDatNew"
                class="chart-box"
              >

              </div>
            </a-card>
          </a-spin>
        </a-col>
        <a-col
          :md="12"
          :sm="24"
        >
          <a-spin :spinning="spinning2">
            <a-card>
              <div
                id="userDistribution"
                class="chart-box"
              ></div>
            </a-card>
          </a-spin>
        </a-col>
      </a-row>

      <a-row
        :gutter="20"
        style="margin-top:20px"
      >
        <a-col
          :md="12"
          :sm="24"
        >
          <a-spin :spinning="spinning3">
            <a-card>
              <div
                id="cardDistribution"
                class="chart-box"
              ></div>
            </a-card>
          </a-spin>
        </a-col>
        <a-col
          :md="12"
          :sm="24"
        >
          <a-spin :spinning="spinning4">
            <a-card>
              <div
                id="banTypeCount"
                class="chart-box"
              ></div>
            </a-card>
          </a-spin>
        </a-col>
      </a-row>

    </div>

    <a-card
      :bordered="false"
      style="margin-top:20px"
    >
      <a-tabs
        v-model="statTab"
        @change="onStatTabChange"
      >
        <a-tab-pane
          key="profile"
          tab="用户画像"
        >
          <div
            class="table-operator"
            style="margin-bottom:12px"
          >
            <a-input-search
              v-model="profileQuery.keyword"
              placeholder="账号/昵称/QQ/设备/IP"
              style="width:240px;margin-right:8px"
              enter-button
              @search="getProfileList"
            />
            <a-select
              v-model="profileQuery.authStatus"
              style="width:140px;margin-right:8px"
            >
              <a-select-option value="">全部授权状态</a-select-option>
              <a-select-option value="valid">有效授权</a-select-option>
              <a-select-option value="permanent">永久授权</a-select-option>
              <a-select-option value="expired">已过期</a-select-option>
            </a-select>
            <a-select
              v-model="profileQuery.softId"
              style="width:160px;margin-right:8px"
            >
              <a-select-option value="">全部软件</a-select-option>
              <a-select-option
                v-for="item in softListEx"
                :key="item.id"
                :value="item.id"
              >{{ item.name }}</a-select-option>
            </a-select>
            <a-button
              type="primary"
              icon="search"
              @click="getProfileList"
            >查询</a-button>
          </div>
          <a-table
            :columns="profileColumns"
            :rowKey="row => row.id"
            :dataSource="profileData"
            :pagination="profilePagination"
            :loading="profileLoading"
            :scroll="{ x: 1500 }"
            :bordered="true"
            size="small"
            @change="handleProfileTableChange"
          >
            <span
              slot="authStatus"
              slot-scope="text"
            >
              <a-tag :color="authStatusColors[text]">{{ text }}</a-tag>
            </span>
            <span
              slot="time"
              slot-scope="text"
            >{{ getFormatDate(text) }}</span>
            <span
              slot="onlineDuration"
              slot-scope="text"
            >{{ formatDuration(text) }}</span>
            <span
              slot="action"
              slot-scope="text, record"
            >
              <a @click="showProfileDetail(record)">详情</a>
            </span>
          </a-table>
        </a-tab-pane>
        <a-tab-pane
          key="trend"
          tab="增长趋势"
        >
          <div
            class="table-operator"
            style="margin-bottom:12px"
          >
            <a-select
              v-model="trendDays"
              style="width:120px;margin-right:8px"
            >
              <a-select-option :value="7">近7天</a-select-option>
              <a-select-option :value="14">近14天</a-select-option>
              <a-select-option :value="30">近30天</a-select-option>
            </a-select>
            <a-button
              type="primary"
              icon="redo"
              @click="getTrend"
            >刷新</a-button>
          </div>
          <a-spin :spinning="trendLoading">
            <div
              id="userStatTrend"
              class="chart-box trend-box"
            ></div>
          </a-spin>
        </a-tab-pane>
      </a-tabs>
    </a-card>

    <a-drawer
      title="用户画像详情"
      :width="720"
      :visible="profileDetail.visible"
      :bodyStyle="{ paddingBottom: 80 }"
      @close="profileDetail.visible = false"
    >
      <a-spin :spinning="profileDetail.loading">
        <div class="detail-grid">
          <div><span>账号</span><strong>{{ profileDetail.user.user }}</strong></div>
          <div><span>昵称</span><strong>{{ profileDetail.user.name }}</strong></div>
          <div><span>软件</span><strong>{{ profileDetail.user.soft_name }}</strong></div>
          <div><span>QQ</span><strong>{{ profileDetail.user.qq }}</strong></div>
          <div><span>授权状态</span><strong>{{ profileDetail.user.authStatus }}</strong></div>
          <div><span>授权到期</span><strong>{{ getFormatDate(profileDetail.user.auth_time) }}</strong></div>
          <div><span>注册时间</span><strong>{{ getFormatDate(profileDetail.user.reg_time) }}</strong></div>
          <div><span>最后登录</span><strong>{{ getFormatDate(profileDetail.user.last_time) }}</strong></div>
          <div><span>点数余额</span><strong>{{ profileDetail.user.point_balance }}</strong></div>
          <div><span>最后IP</span><strong>{{ profileDetail.user.last_ip }}</strong></div>
          <div><span>机器码</span><strong>{{ profileDetail.user.device_code }}</strong></div>
          <div><span>设备</span><strong>{{ profileDetail.user.device_info }}</strong></div>
        </div>

        <h4 style="margin-top:20px">最近登录会话</h4>
        <a-table
          :columns="sessionColumns"
          :rowKey="row => row.login_time + '-' + row.ip"
          :dataSource="profileDetail.sessions"
          :pagination="false"
          size="small"
        >
          <span
            slot="time"
            slot-scope="text"
          >{{ getFormatDate(text) }}</span>
          <span
            slot="onlineDuration"
            slot-scope="text"
          >{{ formatDuration(text) }}</span>
        </a-table>

        <h4 style="margin-top:20px">最近点数流水</h4>
        <a-table
          :columns="pointColumns"
          :rowKey="row => row.add_time + '-' + row.point"
          :dataSource="profileDetail.points"
          :pagination="false"
          size="small"
        >
          <span
            slot="time"
            slot-scope="text"
          >{{ getFormatDate(text) }}</span>
        </a-table>
      </a-spin>
    </a-drawer>
  </div>
</template>

<script>
// import Chart from './Chart.vue'
import * as echarts from 'echarts'
import { listMixin } from '@/utils/listMixin'

const columns = [
  { title: '软件名', align: 'center', sorter: true, dataIndex: 'fromSoftName', width: 100 },
  { title: '类型', align: 'center', sorter: true, dataIndex: 'type', width: 65 },
  { title: '内容', align: 'center', sorter: true, dataIndex: 'content', width: 165, scopedSlots: { customRender: 'longText' } },
  { title: '次数', align: 'center', sorter: true, dataIndex: 'count', width: 65 }
]

const columns2 = [
  { title: '软件名', align: 'center', sorter: true, dataIndex: 'fromSoftName', width: 100 },
  { title: '设备信息', align: 'center', sorter: true, dataIndex: 'deviceInfo', width: 185, scopedSlots: { customRender: 'longText' } },
  { title: '数量', align: 'center', sorter: true, dataIndex: 'count', width: 65 }
]

// 所有软件统计数据概览的列定义
const softStatisColumns = [
  { title: '软件名', align: 'center', dataIndex: 'softName', width: 150, scopedSlots: { customRender: 'softName' } },
  { title: '总用户', align: 'center', dataIndex: 'allCount', width: 90 },
  { title: '今日新增', align: 'center', dataIndex: 'nearly1', width: 90 },
  { title: '7天新增', align: 'center', dataIndex: 'nearly7', width: 90 },
  { title: '30天新增', align: 'center', dataIndex: 'nearly30', width: 90 },
  { title: '24h活跃', align: 'center', dataIndex: 'active24h', width: 90 },
  { title: '有效授权', align: 'center', dataIndex: 'authValid', width: 90 },
  { title: '永久授权', align: 'center', dataIndex: 'authPermanent', width: 90 },
  { title: '已过期', align: 'center', dataIndex: 'authExpired', width: 80 },
  { title: '当前在线', align: 'center', dataIndex: 'onlineCount', width: 90 },
  { title: '累计在线', align: 'center', dataIndex: 'onlineSeconds', width: 110, scopedSlots: { customRender: 'onlineDuration' } },
  { title: '登录次数', align: 'center', dataIndex: 'loginCount', width: 90 },
  { title: '点数余额', align: 'center', dataIndex: 'pointBalance', width: 90 },
  { title: '获得点数', align: 'center', dataIndex: 'pointIn', width: 90 }
]

// 用户画像列定义
const profileColumns = [
  { title: '软件', align: 'center', dataIndex: 'soft_name', width: 110 },
  { title: '账号', align: 'center', dataIndex: 'user', width: 110 },
  { title: '昵称', align: 'center', dataIndex: 'name', width: 100 },
  { title: 'QQ', align: 'center', dataIndex: 'qq', width: 100 },
  { title: '授权状态', align: 'center', dataIndex: 'authStatus', width: 100, scopedSlots: { customRender: 'authStatus' } },
  { title: '注册日期', align: 'center', dataIndex: 'reg_time', width: 150, scopedSlots: { customRender: 'time' } },
  { title: '最后登录', align: 'center', dataIndex: 'last_time', width: 150, scopedSlots: { customRender: 'time' } },
  { title: '登录天数', align: 'center', dataIndex: 'login_days', width: 90 },
  { title: '登录次数', align: 'center', dataIndex: 'login_count', width: 90 },
  { title: '累计在线', align: 'center', dataIndex: 'online_seconds', width: 110, scopedSlots: { customRender: 'onlineDuration' } },
  { title: '获得点数', align: 'center', dataIndex: 'point_in', width: 90 },
  { title: '点数余额', align: 'center', dataIndex: 'point_balance', width: 90 },
  { title: '操作', align: 'center', dataIndex: 'id', width: 80, scopedSlots: { customRender: 'action' } }
]

const authStatusColors = {
  永久授权: 'purple',
  有效授权: 'green',
  已过期: 'red',
  无授权: 'default'
}

const sessionColumns = [
  { title: '登录时间', align: 'center', dataIndex: 'login_time', scopedSlots: { customRender: 'time' } },
  { title: '离线时间', align: 'center', dataIndex: 'logout_time', scopedSlots: { customRender: 'time' } },
  { title: '在线时长', align: 'center', dataIndex: 'online_seconds', scopedSlots: { customRender: 'onlineDuration' } },
  { title: 'IP', align: 'center', dataIndex: 'ip' },
  { title: '机器码', align: 'center', dataIndex: 'device_code' }
]

const pointColumns = [
  { title: '时间', align: 'center', dataIndex: 'add_time', scopedSlots: { customRender: 'time' } },
  { title: '变动点数', align: 'center', dataIndex: 'point' },
  { title: '变动后', align: 'center', dataIndex: 'after_point' },
  { title: '来源', align: 'center', dataIndex: 'from_event_name' },
  { title: '说明', align: 'center', dataIndex: 'remark' }
]

export default {
  mixins: [listMixin],
  components: {
    // Chart
  },
  created () {
    // 保存图表实例用于窗口尺寸变化时自适应，避免图表超出卡片或被裁切
    this._charts = []
  },
  mounted () {
    const serverConfigJson = localStorage.getItem('serverConfig')
    if (serverConfigJson) {
      this.settings = JSON.parse(serverConfigJson)
    }
    window.addEventListener('resize', this.handleChartResize)
    this.getSoftListEx()
    // 创建一个定时器，刷新页面，配置项
    const refTime = this.settings.boardRefreshTime
    if (refTime && refTime > 0) {
      this.timer = setInterval(() => {
        console.info('自动刷新获取数据中，刷新周期(ms)：', refTime)
        this.init()
      }, refTime)
    }
  },
  beforeRouteLeave (to, from, next) {
    window.removeEventListener('resize', this.handleChartResize)
    this._charts.forEach(chart => chart.dispose())
    this._charts = []
    // 销毁组件，避免通过vue-router再次进入时，仍是上次的history缓存的状态
    this.$destroy(true)
    clearInterval(this.timer)
    next()
  },
  data () {
    return {
      timer: 0,
      data: [],
      data2: [],
      entity: {},
      selectedRowKeys: [],
      selectedRowKeys2: [],
      // 所有软件统计数据
      softStatisData: [],
      softStatisLoading: false,
      pagination: {
        current: 1,
        pageSize: 10,
        showTotal: (total, range) => `总数:${total} 当前:${range[0]}-${range[1]}`
      },
      pagination2: {
        current: 1,
        pageSize: 10,
        showTotal: (total, range) => `总数:${total} 当前:${range[0]}-${range[1]}`
      },
      filters: {},
      filters2: {},
      sorter: { field: 'Id', order: 'descend' },
      sorter0: { field: 'Id', order: 'descend' },
      sorter2: { field: 'id', order: 'descend' },
      loading: false,
      loading2: false,
      spinning1: true,
      spinning2: true,
      spinning3: true,
      spinning4: true,
      columns,
      columns2,
      softStatisColumns,
      queryParam: {},
      visible: false,

      getSubStr: (str, length = 20) => {
        return str == null ? '' : str.length < 20 ? str : str.substr(0, length) + '…'
      },
      softListEx: [],
      verList: [],
      eventList: [],

      softId: '',
      title: '',
      behaviorType: 1,

      userDatNewData: [],

      // 用户画像
      overview: {},
      statTab: 'profile',
      profileColumns,
      sessionColumns,
      pointColumns,
      authStatusColors,
      profileData: [],
      profileLoading: false,
      profilePagination: {
        current: 1,
        pageSize: 10,
        showTotal: (total, range) => `总数:${total} 当前:${range[0]}-${range[1]}`
      },
      profileQuery: {
        keyword: '',
        authStatus: '',
        softId: '',
        sortField: 'lastTime',
        sortOrder: 'descend'
      },
      profileDetail: {
        visible: false,
        loading: false,
        user: {},
        sessions: [],
        points: []
      },
      trendDays: 7,
      trendLoading: false,

      settings: {}
    }
  },
  computed: {
    kpiCards () {
      const o = this.overview || {}
      return [
        { title: '累计用户', value: this.formatNum(o.allCount), sub: `今日新增 ${this.formatNum(o.newToday)}`, color: '#1890ff' },
        { title: '24h活跃', value: this.formatNum(o.active24h), sub: `今日登录 ${this.formatNum(o.loginToday)}`, color: '#52c41a' },
        { title: '有效授权', value: this.formatNum(o.authValid), sub: `永久 ${this.formatNum(o.authPermanent)}`, color: '#722ed1' },
        { title: '已过期授权', value: this.formatNum(o.authExpired), sub: '需续费用户', color: '#eb2f96' },
        { title: '点数余额', value: this.formatNum(o.pointBalance), sub: `累计获得 ${this.formatNum(o.pointIn)}`, color: '#fa8c16' },
        { title: '累计在线', value: this.formatDuration(o.onlineSeconds), sub: `今日 ${this.formatDuration(o.onlineSecondsToday)}`, color: '#13c2c2' },
        { title: '登录会话', value: this.formatNum(o.loginCount), sub: `在线设备 ${this.formatNum(o.openSessions)}`, color: '#fa541c' },
        { title: '软件数量', value: this.formatNum(o.softCount), sub: `7天新增 ${this.formatNum(o.new7d)}`, color: '#262626' }
      ]
    }
  },
  methods: {
    init () {
      this.pagination = {
        current: 1,
        pageSize: 10,
        showTotal: (total, range) => `总数:${total} 当前:${range[0]}-${range[1]}`
      }
      this.pagination2 = {
        current: 1,
        pageSize: 10,
        showTotal: (total, range) => `总数:${total} 当前:${range[0]}-${range[1]}`
      }
      this.getUserDatNew()
      this.getUserDistribution()
      this.getCardDistribution()
      this.getBanTypeCount()
      this.getDataList()
      this.getAllSoftStatisData()
      this.getOverview()
      this.getProfileList()
    },
    getFormatDate (nS) {
      return this.TimeHelper.getFormatDate(nS)
    },
    formatNum (value) {
      const number = Number(value || 0)
      return number.toLocaleString('zh-CN')
    },
    formatDuration (seconds) {
      const total = Number(seconds || 0)
      if (total <= 0) return '0分钟'
      const hours = Math.floor(total / 3600)
      const minutes = Math.floor((total % 3600) / 60)
      if (hours > 0) return `${hours}小时${minutes}分`
      const remainSeconds = total % 60
      return minutes > 0 ? `${minutes}分${remainSeconds}秒` : `${remainSeconds}秒`
    },
    handleTableChange (pagination, filters, sorter) {
      this.pagination = { ...pagination }
      this.filters = { ...filters }
      this.sorter = { ...sorter.column ? sorter : this.sorter0 }
      this.getDataRanking()
    },
    handleTableChange2 (pagination, filters, sorter) {
      this.pagination2 = { ...pagination }
      this.filters2 = { ...filters }
      this.sorter2 = { ...sorter }
      this.getUserDeviceInfoRanking()
    },
    getDataList () {
      this.pagination = {
        current: 1,
        pageSize: 10,
        showTotal: (total, range) => `总数:${total} 当前:${range[0]}-${range[1]}`
      }
      this.pagination2 = {
        current: 1,
        pageSize: 10,
        showTotal: (total, range) => `总数:${total} 当前:${range[0]}-${range[1]}`
      }
      this.getSoftStatisData()
      this.getDataRanking()
      this.getUserDeviceInfoRanking()
    },
    // 获取所有软件统计数据，直接列表展示，无需逐个选择软件
    getAllSoftStatisData () {
      this.softStatisLoading = true
      this.$http.post('/myauth/web/getAllSoftStatisData', {}).then(resJson => {
        this.softStatisLoading = false
        if (resJson.success) {
          this.softStatisData = (resJson.result && resJson.result.list) ? resJson.result.list : []
        } else {
          this.$message.error(resJson.msg)
          console.error(resJson)
        }
      }).catch(() => {
        this.softStatisLoading = false
      })
    },
    getSoftStatisData () {
      this.entity = {}
      // 若当前没有选中软件，则不请求单软件统计（列表概览已展示全部）
      if (!this.queryParam.id) {
        return
      }
      this.$http.post('/myauth/web/getSoftStatisData', { id: this.queryParam.id }).then(resJson => {
        if (resJson.success) {
          this.entity = resJson.result
        } else {
          this.$message.error(resJson.msg)
          console.error(resJson)
        }
      })
    },
    setRowKey (o) {
      return { id: Math.random(), ...o }
    },
    getDataRanking () {
      this.selectedRowKeys = []
      this.data = []
      this.loading = true
      this.$http
        .post('/myauth/web/getDataRanking', {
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
            if (result.list && result.list.length) {
              this.data = result.list.map(this.setRowKey)
            }
            const pagination = { ...this.pagination }
            pagination.total = result.total
            this.pagination = pagination
          } else {
            this.$message.error(resJson.msg)
          }
        })
    },
    getUserDeviceInfoRanking () {
      this.selectedRowKeys2 = []
      this.data2 = []
      this.loading2 = true
      this.$http
        .post('/myauth/web/getUserDeviceInfoRanking', {
          pageIndex: this.pagination2.current,
          pageSize: this.pagination2.pageSize,
          orders2: {
            column: this.sorter.order ? this.sorter.field || 'id' : null,
            asc: this.sorter.order == 'ascend' ? true : this.sorter.order == 'descend' ? false : null
          },
          // ...this.filters
          ...this.queryParam
        })
        .then(resJson => {
          this.loading2 = false
          if (resJson.success) {
            let result = []
            result = resJson.result
            if (result.list && result.list.length) {
              this.data2 = result.list.map(this.setRowKey)
            }
            const pagination = { ...this.pagination2 }
            pagination.total = result.total
            this.pagination2 = pagination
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
            // 默认选中第一个软件，用于排行与统计
            this.queryParam.id = resJson.result[0].id
            this.init()
          } else {
            // 无软件时也加载一次全局统计（无数据）
            this.init()
          }
        } else {
          this.$message.error(resJson.msg)
          console.error(resJson)
        }
      })
    },
    softChange (value) {
      if (value) { this.getDataList() }
    },
    filterOption (input, option) {
      return (
        option.componentOptions.children[0].text.toLowerCase().indexOf(input.toLowerCase()) >= 0
      )
    },
    handleChartResize () {
      this._charts.forEach(chart => {
        if (chart && !chart.isDisposed()) {
          chart.resize()
        }
      })
    },
    getChart (id) {
      const chartDom = document.getElementById(id)
      const chart = echarts.getInstanceByDom(chartDom) || echarts.init(chartDom)
      if (this._charts.indexOf(chart) === -1) {
        this._charts.push(chart)
      }
      return chart
    },
    setLineData (id, data, xField, yField, titleText = '未设置标题') {
      const myChart = this.getChart(id)
      const option = {
        title: {
          text: titleText,
          // subtext: 'Fake Data',
          left: 'center'
        },
        legend: {},
        tooltip: {},
        dataset: {
          source: data
        },
        xAxis: { type: 'category' },
        yAxis: {},
        series: [{
          type: 'line',
          encode: {
            x: xField,
            y: yField
          }
        }]
      }

      option && myChart.setOption(option)
    },
    setPieData (id, data, itemName, value, titleText = '未设置标题') {
      const myChart = this.getChart(id)
      const option = {
        title: {
          text: titleText,
          // subtext: 'Fake Data',
          left: 'center'
        },
        tooltip: {
          trigger: 'item'
        },
        legend: {
          orient: 'vertical',
          left: 'left'
        },
        dataset: {
          source: data
        },
        series: [
          {
            type: 'pie',
            radius: '50%',
            encode: {
              itemName,
              value
            }
          }
        ]
      }

      option && myChart.setOption(option)
    },
    setBarData (id, data, xField, yField, titleText = '未设置标题') {
      const myChart = this.getChart(id)
      const option = {
        title: {
          text: titleText,
          // subtext: 'Fake Data',
          left: 'center'
        },
        legend: {},
        tooltip: {},
        dataset: {
          source: data
        },
        xAxis: { type: 'category' },
        yAxis: {},
        series: [{
          type: 'bar',
          encode: {
            x: xField,
            y: yField
          }
        }]
      }

      myChart.setOption(option)
    },
    getUserDatNew () {
      this.spinning1 = true
      this.$http.get('/myauth/web/getUserDatNew').then(resJson => {
        this.spinning1 = false
        if (resJson.success) {
          if (resJson.result.list.length > 0) {
            this.setLineData('userDatNew', resJson.result.list, 'date', 'count', '近7天每日新增用户数')
          }
        } else {
          this.$message.error(resJson.msg)
        }
      })
    },
    getUserDistribution () {
      this.spinning2 = true
      this.$http.get('/myauth/web/getUserDistribution').then(resJson => {
        this.spinning2 = false
        if (resJson.success) {
          if (resJson.result.list.length > 0) {
            this.setPieData('userDistribution', resJson.result.list, 'fromSoftName', 'count', '用户分布比例')
          }
        } else {
          this.$message.error(resJson.msg)
        }
      })
    },
    getCardDistribution () {
      this.spinning3 = true
      this.$http.get('/myauth/web/getCardDistribution').then(resJson => {
        this.spinning3 = false
        if (resJson.success) {
          if (resJson.result.list.length > 0) {
            this.setPieData('cardDistribution', resJson.result.list, 'desc', 'count', '卡密状态比例')
          }
        } else {
          this.$message.error(resJson.msg)
        }
      })
    },
    getBanTypeCount () {
      this.spinning4 = true
      this.$http.get('/myauth/web/getBanTypeCount').then(resJson => {
        this.spinning4 = false
        if (resJson.success) {
          if (resJson.result.list.length > 0) {
            this.setPieData('banTypeCount', resJson.result.list, 'type', 'count', '封禁类型数量')
          }
        } else {
          this.$message.error(resJson.msg)
        }
      })
    },
    getOverview () {
      this.$http.post('/myauth/web/getUserStatOverview', {}).then(resJson => {
        if (resJson.success) {
          this.overview = resJson.result || {}
        } else {
          this.$message.error(resJson.msg)
        }
      })
    },
    getProfileList () {
      this.profileLoading = true
      this.$http.post('/myauth/web/getUserProfileList', {
        pageIndex: this.profilePagination.current,
        pageSize: this.profilePagination.pageSize,
        keyword: this.profileQuery.keyword,
        authStatus: this.profileQuery.authStatus,
        softId: this.profileQuery.softId || null,
        sortField: this.profileQuery.sortField,
        sortOrder: this.profileQuery.sortOrder
      }).then(resJson => {
        this.profileLoading = false
        if (resJson.success) {
          this.profileData = resJson.result.list || []
          this.profilePagination = { ...this.profilePagination, total: resJson.result.total || 0 }
        } else {
          this.$message.error(resJson.msg)
        }
      }).catch(() => {
        this.profileLoading = false
      })
    },
    handleProfileTableChange (pagination, filters, sorter) {
      this.profilePagination = { ...pagination }
      const sortMap = {
        reg_time: 'regTime',
        last_time: 'lastTime',
        point_in: 'pointIn',
        point_balance: 'point',
        online_seconds: 'onlineSeconds',
        login_count: 'loginCount',
        login_days: 'loginDays',
        user: 'userName'
      }
      this.profileQuery.sortField = sorter && sorter.field ? (sortMap[sorter.field] || 'lastTime') : 'lastTime'
      this.profileQuery.sortOrder = sorter && sorter.order === 'ascend' ? 'asc' : 'desc'
      this.getProfileList()
    },
    showProfileDetail (record) {
      this.profileDetail.visible = true
      this.profileDetail.loading = true
      this.profileDetail.user = record
      this.profileDetail.sessions = []
      this.profileDetail.points = []
      this.$http.post('/myauth/web/getUserProfileDetail', { userId: record.id }).then(resJson => {
        this.profileDetail.loading = false
        if (resJson.success) {
          this.profileDetail.user = resJson.result.user || {}
          this.profileDetail.sessions = resJson.result.sessions || []
          this.profileDetail.points = resJson.result.points || []
        } else {
          this.$message.error(resJson.msg)
        }
      }).catch(() => {
        this.profileDetail.loading = false
      })
    },
    onStatTabChange (key) {
      if (key === 'trend') {
        this.getTrend()
      }
    },
    getTrend () {
      this.trendLoading = true
      this.$http.post('/myauth/web/getUserStatTrend', {
        days: this.trendDays,
        softId: this.profileQuery.softId || null
      }).then(resJson => {
        this.trendLoading = false
        if (!resJson.success) {
          this.$message.error(resJson.msg)
          return
        }
        const list = (resJson.result && resJson.result.list) || []
        this.$nextTick(() => {
          const myChart = this.getChart('userStatTrend')
          myChart.setOption({
            title: { text: '用户增长 / 活跃 / 点数趋势', left: 'center' },
            tooltip: { trigger: 'axis' },
            legend: { data: ['新增用户', '登录次数', '获得点数', '在线小时'], top: 30 },
            grid: { top: 80, left: 50, right: 50, bottom: 40 },
            xAxis: { type: 'category', data: list.map(item => item.date) },
            yAxis: [
              { type: 'value', name: '数量' },
              { type: 'value', name: '在线小时' }
            ],
            series: [
              { name: '新增用户', type: 'line', smooth: true, data: list.map(item => item.newUsers) },
              { name: '登录次数', type: 'line', smooth: true, data: list.map(item => item.loginCount) },
              { name: '获得点数', type: 'line', smooth: true, data: list.map(item => item.pointIn) },
              {
                name: '在线小时',
                type: 'bar',
                yAxisIndex: 1,
                data: list.map(item => Math.round((item.onlineSeconds || 0) / 36) / 100)
              }
            ]
          }, true)
        })
      }).catch(() => {
        this.trendLoading = false
      })
    }
  }
}
</script>

<style lang="less" scoped>
.chart-box {
  width: 100%;
  height: 600px;
}

.trend-box {
  height: 420px;
}

.kpi-row {
  margin-bottom: 4px;
}

.kpi-card {
  background: #fff;
  border: 1px solid #e8e8e8;
  border-radius: 8px;
  padding: 14px 16px;
  margin-bottom: 16px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
  transition: box-shadow 0.2s, border-color 0.2s;

  &:hover {
    border-color: #91d5ff;
    box-shadow: 0 3px 10px rgba(0, 0, 0, 0.08);
  }

  .kpi-title {
    color: #595959;
    font-size: 12px;
  }

  .kpi-value {
    font-size: 26px;
    font-weight: 600;
    line-height: 36px;
    margin-top: 4px;
  }

  .kpi-sub {
    color: #8c8c8c;
    font-size: 12px;
  }
}

.detail-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 16px;

  div {
    display: flex;
    justify-content: space-between;
    border-bottom: 1px solid #f0f0f0;
    padding-bottom: 6px;
  }

  span {
    color: #8c8c8c;
  }
}

@media (max-width: 768px) {
  .chart-box {
    height: 360px;
  }

  .detail-grid {
    grid-template-columns: 1fr;
  }
}
</style>
