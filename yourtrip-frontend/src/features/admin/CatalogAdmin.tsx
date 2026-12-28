import { Form, Input, Select } from '../../shared/ui/Validation'
import { ticketLabel } from '../places/TicketPrice'
import { AdminTable } from './AdminTable'
import { Icon } from '../../shared/ui/Icon'
import { CrowdEditor } from './CrowdEditor'
import { useEffect, useState, type FormEvent } from 'react'
import type { Destination } from '../places/types'

interface Area { id: number; city: string; name: string }

export function CatalogAdmin({crowd}:{crowd:boolean}) {
  const [areas, setAreas] = useState<Area[]>([])
  const [places, setPlaces] = useState<Destination[]>([])
  const [editing, setEditing] = useState<Destination | 'new' | null>(null)
  const [busy, setBusy] = useState(false)
  const [failed,setFailed]=useState(false)
  const [message, setMessage] = useState('')

  async function request(url: string, method = 'GET', body?: unknown) {
    const response = await fetch(url, {
      method, headers: { 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
    if (response.status === 401) throw new Error('Phiên đăng nhập đã hết hạn.')
    if (!response.ok) throw new Error(response.status === 400 ? 'Kiểm tra lại thông tin điểm đến.' : 'Yêu cầu thất bại. Hãy tải lại danh sách.')
    return response
  }

  async function reload() {
    const response = await request('/api/destinations')
    setPlaces(await response.json())
  }

  async function run(action: () => Promise<void>) {
    setBusy(true)
    setFailed(false)
    setMessage('')
    try { await action() } catch (error) {
      setFailed(true)
      setMessage(error instanceof Error ? error.message : 'Không thể kết nối.')
    } finally { setBusy(false) }
  }

  useEffect(() => {
    void run(async () => {
      if(!crowd) await reload()
      setAreas(await (await request('/api/admin/areas')).json())
    })
  }, [])

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    const item = editing
    if (!item) return
    void run(async () => {
      await request('/api/admin/destinations' + (item === 'new' ? '' : '/' + item.id),
        item === 'new' ? 'POST' : 'PUT', {
          name: data.get('name'), category: data.get('category'), interest: data.get('interest'),
          areaId: Number(data.get('area')), estimatedVnd: Number(data.get('cost')),
        })
      setEditing(null)
      await reload()
      setMessage('Đã lưu điểm đến.')
    })
  }

  function toggle(place: Destination) {
    const verb = place.open ? 'đóng' : 'mở lại'
    if (!window.confirm('Bạn đã xác nhận với đầu mối để ' + verb + ' ' + place.name + '?')) return
    void run(async () => {
      await request('/api/admin/destinations/' + place.id + '/status', 'PATCH', { open: !place.open })
      await reload()
      setMessage('Đã cập nhật trạng thái.')
    })
  }

  useEffect(()=>{
    if(editing) document.querySelector<HTMLInputElement>('.management input[name=name]')?.focus()
  },[editing])
  const selected = editing && editing !== 'new' ? editing : null
  return <>
    {(!editing||!failed)&&<p role={failed?"alert":"status"}>{busy ? 'Đang xử lý…' : message}</p>}
    {failed && !areas.length && <button onClick={()=>location.reload()}>Thử lại</button>}
    <div hidden={crowd}>
    <div className="section-title"><p>{places.length} địa điểm</p>
      <div className="actions"><button disabled={busy} onClick={() => setEditing('new')}><Icon name="plus"/>Thêm điểm đến</button>
      <button disabled={busy} onClick={() => void run(reload)}>Tải lại</button>
      </div></div>
      {editing && <Form key={selected?.id ?? 'new'} onSubmit={save} onChange={()=>{if(failed)setMessage('')}}>
        <h2>{selected ? 'Sửa điểm đến' : 'Điểm đến mới'}</h2>
        <label>Tên điểm đến<Input name="name" maxLength={180} required defaultValue={selected?.name} /></label>
        <label>Khu vực<Select name="area" required defaultValue={selected?.areaId}>{areas.map(a =>
          <option key={a.id} value={a.id}>{a.city} · {a.name}</option>)}</Select></label>
        <label>Nhóm hoạt động<Input name="category" required maxLength={80} defaultValue={selected?.category}/></label>
        <label>Sở thích<Input name="interest" required maxLength={80} defaultValue={selected?.interest}/></label>
        <label>Chi phí dự kiến (VND)<Input name="cost" required type="number" min="0" step="1" max={Number.MAX_SAFE_INTEGER} defaultValue={selected?.costConfirmed ? selected.estimatedVnd ?? '' : ''}/></label>
        <div className="actions"><button disabled={busy}>Lưu</button>
        <button type="button" disabled={busy} onClick={() => setEditing(null)}>Hủy</button></div>
        {failed&&message&&<p className="form-error" role="alert">{message}</p>}
      </Form>}
      <AdminTable rows={places} busy={busy||failed} label="Tìm điểm đến" placeholder="Tên, khu vực hoặc ID"
        search={p=>[p.name,p.city,p.area,p.category,p.interest,p.geoapifyPlaceId,'#'+p.id]}
        filters={[
          ['Khu vực',p=>p.area],['Nhóm hoạt động',p=>p.category],
          ['Trạng thái',p=>p.open?'Đang mở':'Đang đóng',['Đang mở','Đang đóng']]
        ]}
        sorts={[
          ['Theo mã',p=>p.id],['Mới nhất',p=>p.id,'desc'],
          ['Tên A–Z',p=>p.name],['Tên Z–A',p=>p.name,'desc'],
          ['Chi phí nhập tay tăng',p=>p.costConfirmed?p.estimatedVnd:null],
          ['Chi phí nhập tay giảm',p=>p.costConfirmed?p.estimatedVnd:null,'desc']
        ]}>
      {page=><table className="catalog-list">
        <thead><tr><th>Điểm đến</th><th>Nhóm / Sở thích</th><th>Chi phí dự kiến</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
        <tbody>{page.map(p=><tr key={p.id}>
          <td><strong>{p.name}</strong><small>{p.address || [p.area,p.city].join(' · ')}</small></td>
          <td>{p.category}<small>{p.interest}</small></td>
          <td>
            {(p.price || !p.costConfirmed || p.estimatedVnd==null) && ticketLabel(p.price,p.costKind)}
            {p.costConfirmed && p.estimatedVnd!=null && <small>Nhập tay · {p.estimatedVnd.toLocaleString('vi-VN')} ₫</small>}
          </td>
          <td>{p.open?'Đang mở':'Đang đóng'}</td>
          <td><div className="actions">
            <button disabled={busy} onClick={()=>setEditing(p)}><Icon name="pen"/>Sửa</button>
            <button disabled={busy} onClick={()=>toggle(p)}>{p.open?'Đóng điểm':'Mở lại'}</button>
          </div></td>
        </tr>)}</tbody>
      </table>}
      </AdminTable>
    </div>
    {crowd && <CrowdEditor areas={areas}/>}
  </>
}
