import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import {
  Alert,
  Button,
  Card,
  Col,
  Input,
  message,
  Row,
  Space,
  Statistic,
  Table,
  Tabs,
  Tag,
  Typography,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { apiAdminGet, apiPost, getToken, setToken, clearToken } from './api/client'
import type { PageResult } from './api/client'

interface AdminSummary {
  bookingsPending: number
  bookingsPaid: number
  bookingsCancelled: number
  bookingsRefunded: number
  bookingsRescheduled: number
  paymentsSuccessful: number
  refundsCount: number
  sessionsCount: number
  outboxNew: number
  outboxSent: number
  outboxFailed: number
}

interface SessionRow {
  id: number
  venueId: number
  title: string
  startTime: string
  endTime: string
  status: string
  totalQuota: number
  availableQuota: number
}

interface BookingRow {
  id: number
  userId: number
  sessionId: number
  ticketTypeId: number
  quantity: number
  amount: number
  status: string
  idempotencyKey: string
  createdAt: string
}

interface RefundRow {
  id: number
  bookingId: number
  amount: number
  feeAmount: number
  reason: string
  status: string
  idempotencyKey: string
  createdAt: string
}

interface OutboxRow {
  id: number
  aggregateType: string
  aggregateId: string
  eventType: string
  status: string
  retryCount: number
  createdAt: string
}

function StatusTag({ value }: { value: string }) {
  const colors: Record<string, string> = {
    PENDING: 'warning', PAID: 'success', USED: 'default', CANCELLED: 'default',
    REFUNDED: 'error', RESCHEDULED: 'processing',
    NEW: 'processing', SENT: 'success', FAILED: 'error',
    REQUESTED: 'warning', APPROVED: 'processing', SUCCESS: 'success',
    ON_SALE: 'success', ACTIVE: 'success',
  }
  return <Tag color={colors[value] ?? 'default'}>{value}</Tag>
}

export function AdminPage() {
  const [token, setTokenState] = useState<string | null>(getToken())
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [loggingIn, setLoggingIn] = useState(false)

  const summaryQuery = useQuery({
    queryKey: ['admin-summary'],
    queryFn: () => apiAdminGet<AdminSummary>('/admin/summary'),
    enabled: Boolean(token),
    refetchInterval: 10000,
  })
  const sessionsQuery = useQuery({
    queryKey: ['admin-sessions'],
    queryFn: () => apiAdminGet<PageResult<SessionRow>>('/admin/sessions?page=1&page_size=20'),
    enabled: Boolean(token),
  })
  const bookingsQuery = useQuery({
    queryKey: ['admin-bookings'],
    queryFn: () => apiAdminGet<PageResult<BookingRow>>('/admin/bookings?page=1&page_size=20'),
    enabled: Boolean(token),
  })
  const refundsQuery = useQuery({
    queryKey: ['admin-refunds'],
    queryFn: () => apiAdminGet<PageResult<RefundRow>>('/admin/refunds?page=1&page_size=20'),
    enabled: Boolean(token),
  })
  const outboxQuery = useQuery({
    queryKey: ['admin-outbox'],
    queryFn: () => apiAdminGet<PageResult<OutboxRow>>('/admin/outbox?page=1&page_size=20'),
    enabled: Boolean(token),
    refetchInterval: 10000,
  })

  const login = async () => {
    setLoggingIn(true)
    try {
      const response = await apiPost<{ token: string }>('/auth/login', { email, password })
      setToken(response.token)
      setTokenState(response.token)
      message.success('登录成功')
    } catch (error) {
      message.error(error instanceof Error ? error.message : '登录失败')
    } finally {
      setLoggingIn(false)
    }
  }

  const registerAdmin = async () => {
    const adminEmail = `admin-${Math.random().toString(36).slice(2, 8)}@example.com`
    try {
      await apiPost('/auth/register', {
        firstName: 'Admin', lastName: 'Dev', email: adminEmail,
        password: password || 'Passw0rd!', city: 'Beijing', role: 'ADMIN',
      })
      setEmail(adminEmail)
      if (password) setPassword(password)
      message.success(`管理员已创建：${adminEmail}（已填入登录框，密码沿用输入框）`)
    } catch (error) {
      message.error(error instanceof Error ? error.message : '创建失败')
    }
  }

  if (!token) {
    return (
      <div className="page" style={{ maxWidth: 480, margin: '80px auto' }}>
        <Card title="票务运营后台 · 登录（ADMIN）">
          <Space direction="vertical" style={{ width: '100%' }} size={12}>
            <Input placeholder="admin 邮箱" value={email} onChange={(e) => setEmail(e.target.value)} />
            <Input.Password placeholder="密码" value={password} onChange={(e) => setPassword(e.target.value)} />
            <Button type="primary" block loading={loggingIn} onClick={() => void login()}>
              登录
            </Button>
            <Button block onClick={() => void registerAdmin()}>
              一键注册测试管理员
            </Button>
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              注册接口允许指定 ADMIN 角色，仅供本地联调；生产应改为管理员邀请/审批。
            </Typography.Text>
          </Space>
        </Card>
      </div>
    )
  }

  const summary = summaryQuery.data
  const errorBanner = (error: unknown) =>
    error instanceof Error ? <Alert type="error" showIcon message={error.message} style={{ marginBottom: 16 }} /> : null

  const sessionsColumns: ColumnsType<SessionRow> = [
    { title: 'ID', dataIndex: 'id', width: 70 },
    { title: '标题', dataIndex: 'title' },
    { title: '状态', dataIndex: 'status', width: 110, render: (v: string) => <StatusTag value={v} /> },
    { title: '总名额', dataIndex: 'totalQuota', width: 100 },
    { title: '剩余', dataIndex: 'availableQuota', width: 100 },
    { title: '开场', dataIndex: 'startTime', width: 190 },
  ]

  const bookingsColumns: ColumnsType<BookingRow> = [
    { title: '订单', dataIndex: 'id', width: 80 },
    { title: '用户', dataIndex: 'userId', width: 80 },
    { title: '场次', dataIndex: 'sessionId', width: 80 },
    { title: '金额', dataIndex: 'amount', width: 100 },
    { title: '状态', dataIndex: 'status', width: 130, render: (v: string) => <StatusTag value={v} /> },
    { title: '幂等键', dataIndex: 'idempotencyKey', ellipsis: true },
    { title: '创建时间', dataIndex: 'createdAt', width: 190 },
  ]

  const refundsColumns: ColumnsType<RefundRow> = [
    { title: '退款单', dataIndex: 'id', width: 80 },
    { title: '订单', dataIndex: 'bookingId', width: 80 },
    { title: '退款额', dataIndex: 'amount', width: 100 },
    { title: '手续费', dataIndex: 'feeAmount', width: 100 },
    { title: '状态', dataIndex: 'status', width: 110, render: (v: string) => <StatusTag value={v} /> },
    { title: '原因', dataIndex: 'reason', ellipsis: true },
    { title: '审批单', dataIndex: 'approvalId', ellipsis: true },
  ]

  const outboxColumns: ColumnsType<OutboxRow> = [
    { title: 'ID', dataIndex: 'id', width: 80 },
    { title: '事件', dataIndex: 'eventType', width: 200 },
    { title: '聚合', dataIndex: 'aggregateType', width: 110 },
    { title: '聚合 ID', dataIndex: 'aggregateId', width: 100 },
    { title: '状态', dataIndex: 'status', width: 100, render: (v: string) => <StatusTag value={v} /> },
    { title: '重试', dataIndex: 'retryCount', width: 70 },
    { title: '创建时间', dataIndex: 'createdAt', width: 190 },
  ]

  return (
    <div className="page">
      <Card
        title="票务运营后台"
        extra={
          <Space>
            <Button onClick={() => { sessionsQuery.refetch(); bookingsQuery.refetch(); refundsQuery.refetch(); outboxQuery.refetch(); summaryQuery.refetch() }}>
              全部刷新
            </Button>
            <Button danger onClick={() => { clearToken(); setTokenState(null) }}>退出</Button>
          </Space>
        }
      >
        <Row gutter={16} style={{ marginBottom: 16 }}>
          <Col span={4}><Statistic title="待支付" value={summary?.bookingsPending ?? 0} /></Col>
          <Col span={4}><Statistic title="已支付" value={summary?.bookingsPaid ?? 0} /></Col>
          <Col span={4}><Statistic title="已退款" value={summary?.bookingsRefunded ?? 0} /></Col>
          <Col span={4}><Statistic title="支付成功笔数" value={summary?.paymentsSuccessful ?? 0} /></Col>
          <Col span={4}><Statistic title="退款单数" value={summary?.refundsCount ?? 0} /></Col>
          <Col span={4}>
            <Statistic
              title="Outbox 发送失败"
              value={summary?.outboxFailed ?? 0}
              valueStyle={{ color: (summary?.outboxFailed ?? 0) > 0 ? '#cf1322' : undefined }}
            />
          </Col>
        </Row>

        {errorBanner(sessionsQuery.error)}
        {errorBanner(bookingsQuery.error)}
        {errorBanner(refundsQuery.error)}
        {errorBanner(outboxQuery.error)}

        <Tabs
          items={[
            {
              key: 'sessions',
              label: `场次 (${sessionsQuery.data?.total ?? 0})`,
              children: (
                <Table
                  rowKey="id"
                  size="small"
                  loading={sessionsQuery.isLoading}
                  columns={sessionsColumns}
                  dataSource={sessionsQuery.data?.items ?? []}
                  pagination={{ pageSize: 10 }}
                />
              ),
            },
            {
              key: 'bookings',
              label: `订单 (${bookingsQuery.data?.total ?? 0})`,
              children: (
                <Table
                  rowKey="id"
                  size="small"
                  loading={bookingsQuery.isLoading}
                  columns={bookingsColumns}
                  dataSource={bookingsQuery.data?.items ?? []}
                  pagination={{ pageSize: 10 }}
                />
              ),
            },
            {
              key: 'refunds',
              label: `退款 (${refundsQuery.data?.total ?? 0})`,
              children: (
                <Table
                  rowKey="id"
                  size="small"
                  loading={refundsQuery.isLoading}
                  columns={refundsColumns}
                  dataSource={refundsQuery.data?.items ?? []}
                  pagination={{ pageSize: 10 }}
                />
              ),
            },
            {
              key: 'outbox',
              label: `Outbox (${outboxQuery.data?.total ?? 0})`,
              children: (
                <Table
                  rowKey="id"
                  size="small"
                  loading={outboxQuery.isLoading}
                  columns={outboxColumns}
                  dataSource={outboxQuery.data?.items ?? []}
                  pagination={{ pageSize: 10 }}
                />
              ),
            },
          ]}
        />
      </Card>
    </div>
  )
}