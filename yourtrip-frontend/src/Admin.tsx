import { CrowdEditor } from './CrowdEditor'
import { useEffect, useState, type FormEvent } from 'react'
import type { Destination } from './main'

interface Area { id: number; city: string; name: string }

export function Admin() {
  const [crowd,setCrowd] = useState(false)
  const [areas, setAreas] = useState<Area[]>([])
  const [places, setPlaces] = useState<Destination[]>([])
  const [editing, setEditing] = useState<Destination | 'new' | null>(null)
  const [busy, setBusy] = useState(false)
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
    setMessage('')
    try { await action() } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Không thể kết nối.')
    } finally { setBusy(false) }
  }

  useEffect(() => {
    void run(async () => {
      setAreas(await (await request('/api/admin/areas')).json())
      await reload()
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
  return <><main className="management">
    <h1>Quản trị</h1>
    <div className="switcher">
      <button aria-pressed={!crowd} onClick={()=>setCrowd(false)}>Quản lý điểm đến</button>
      <button aria-pressed={crowd} onClick={()=>setCrowd(true)}>Độ đông khu vực</button>
    </div>
    <p role="status">{busy ? 'Đang xử lý…' : message}</p>
    <div hidden={crowd}>
    <div className="section-title"><h2>Điểm đến ({places.length})</h2>
      <div className="actions"><button disabled={busy} onClick={() => setEditing('new')}>Thêm điểm đến</button>
      <button disabled={busy} onClick={() => void run(reload)}>Tải lại</button>
      </div></div>
      {editing && <form key={selected?.id ?? 'new'} onSubmit={save}>
        <h2>{selected ? 'Sửa điểm đến' : 'Điểm đến mới'}</h2>
        <label>Tên điểm đến<input name="name" maxLength={180} required defaultValue={selected?.name} /></label>
        <label>Khu vực<select name="area" required defaultValue={selected?.areaId}>{areas.map(a =>
          <option key={a.id} value={a.id}>{a.city} · {a.name}</option>)}</select></label>
        <label>Nhóm hoạt động<input name="category" required maxLength={80} defaultValue={selected?.category}/></label>
        <label>Sở thích<input name="interest" required maxLength={80} defaultValue={selected?.interest}/></label>
        <label>Chi phí dự kiến (VND)<input name="cost" required type="number" min="0" step="1" max={Number.MAX_SAFE_INTEGER} defaultValue={selected?.costConfirmed ? selected.estimatedVnd ?? '' : ''}/></label>
        <div className="actions"><button disabled={busy}>Lưu</button>
        <button type="button" disabled={busy} onClick={() => setEditing(null)}>Hủy</button></div>
      </form>}
      <table>
        <thead><tr><th>Điểm đến</th><th>Nhóm / Sở thích</th><th>Chi phí dự kiến</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
        <tbody>{places.map(p=><tr key={p.id}>
          <td><strong>{p.name}</strong><small>{p.city} · {p.area}</small></td>
          <td>{p.category}<small>{p.interest}</small></td>
          <td>{p.costConfirmed && p.estimatedVnd!=null?p.estimatedVnd.toLocaleString('vi-VN')+' ₫':'Chưa có giá'}</td>
          <td>{p.open?'Đang mở':'Đang đóng'}</td>
          <td><div className="actions">
            <button disabled={busy} onClick={()=>setEditing(p)}>Sửa</button>
            <button disabled={busy} onClick={()=>toggle(p)}>{p.open?'Đóng điểm':'Mở lại'}</button>
          </div></td>
        </tr>)}</tbody>
      </table>
      {!busy && !places.length && !message && <p>Chưa có điểm đến.</p>}
    </div>
    <div hidden={!crowd}><CrowdEditor areas={areas}/></div>
  </main></>
}
