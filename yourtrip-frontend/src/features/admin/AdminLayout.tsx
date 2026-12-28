import { Skeleton } from '../../shared/ui/Motion'
import type { Ticket } from '../places/types'
import { ImageAdmin, ReviewAdmin } from './CommunityAdmin'
import { Form, Input, Select } from '../../shared/ui/Validation'
import { AdminTable } from './AdminTable'
import { useRef, useEffect, useState, type FormEvent } from 'react'
import { CatalogAdmin } from './CatalogAdmin'
import { region } from '../../shared/config/Region'
import type { Destination } from '../places/types'
import { ticketLabel } from '../places/TicketPrice'
import { Icon } from '../../shared/ui/Icon'
import './admin.css'

const pages = [
  ['/admin','Tổng quan','grid'], ['/admin/tickets','Giá vé tham quan','ticket'],
  ['/admin/customers','Tài khoản khách hàng','users'], ['/admin/destinations','Điểm đến','pin'],
  ['/admin/crowd','Độ đông khu vực','bars'],
  ['/admin/images','Hình ảnh địa điểm','photo'], ['/admin/reviews','Duyệt đánh giá','review'],
] as const

const storageKey='yourtrip.admin.collapsed'
type AdminProps={route:string;email:string;logout:()=>void;busy:boolean;message:string}
export function Admin({route,email,logout,busy,message}:AdminProps) {
  const current=pages.slice(1).find(([path])=>route===path || route.startsWith(path+'/')) ?? pages[0]
  const [compact,setCompact]=useState(()=>{
    try{return localStorage.getItem(storageKey)==='true'}catch{return false}
  })
  const drawer=useRef<HTMLDialogElement>(null)
  const trigger=useRef<HTMLButtonElement>(null)
  const [open,setOpen]=useState(false)
  useEffect(()=>{
    if(!open)return
    const panel=drawer.current!
    const root=document.documentElement
    const previous=root.style.overflow
    const desktop=matchMedia('(min-width: 961px)')
    const resize=()=>{if(desktop.matches)setOpen(false)}
    root.style.overflow='hidden'
    panel.showModal()
    panel.querySelector('button')?.focus()
    desktop.addEventListener('change',resize)
    return ()=>{
      desktop.removeEventListener('change',resize)
      panel.close()
      root.style.overflow=previous
      if(!desktop.matches)trigger.current?.focus()
    }
  },[open])

  function navigation(mobile:boolean){
    const close=()=>setOpen(false)
    return <>
      <div className="rail-head">
        <a className="brand" href="/" aria-label="YourTrip"><Icon name="compass"/><b>Your<span>Trip</span></b></a>
        {mobile&&<button aria-label="Đóng menu quản trị" onClick={close}><Icon name="close"/></button>}
      </div>
      <nav aria-label="Quản trị">
        {pages.map(([url,label,icon])=><a key={url} href={url} aria-label={label}
          aria-current={current[0]===url?'page':undefined} onClick={close}>
          <Icon name={icon}/><span>{label}</span></a>)}
      </nav>
      <a href="/" className="return" aria-label="Về YourTrip" onClick={close}><Icon name="back"/><span>Về YourTrip</span></a>
    </>
  }
  return <div className={'office'+(compact?' compact':'')}>
    <aside className="rail" id="office-nav">{navigation(false)}</aside>
    <dialog className="rail drawer" id="mobile-nav" ref={drawer} aria-label="Menu quản trị"
      onCancel={e=>{e.preventDefault();setOpen(false)}}
      onClick={e=>{if(e.clientX>=e.currentTarget.getBoundingClientRect().right)setOpen(false)}}
      onKeyDown={e=>{
        if(e.key!=='Tab')return
        const items=e.currentTarget.querySelectorAll<HTMLElement>('a,button')
        const first=items[0],last=items[items.length-1]
        if(e.shiftKey && document.activeElement===first){e.preventDefault();last.focus()}
        if(!e.shiftKey && document.activeElement===last){e.preventDefault();first.focus()}
      }}>{navigation(true)}</dialog>
    <header className="office-bar">
      <button className="collapse" aria-controls="office-nav" aria-expanded={!compact}
        aria-label={compact?'Mở rộng thanh bên':'Thu gọn thanh bên'} title={compact?'Mở rộng thanh bên':'Thu gọn thanh bên'}
        onClick={()=>{setCompact(!compact);try{localStorage.setItem(storageKey,String(!compact))}catch{/* Session only */}}}>
        <Icon name="side"/></button>
      <button ref={trigger} className="office-menu" aria-label="Mở menu quản trị" aria-controls="mobile-nav" aria-expanded={open}
        onClick={()=>setOpen(true)}><Icon name="menu"/></button>
      <strong>Quản trị</strong>
      <span className="admin-email" title={email}>{email}</span>
      <button disabled={busy} aria-label="Đăng xuất" title="Đăng xuất" onClick={logout}><Icon name="exit"/><span>Đăng xuất</span></button>
    </header>
    <main className="management">
      {message&&<p role="alert">{message}</p>}
      <h1>{current[1]}</h1>
      {current===pages[0]?<Overview/>:current===pages[1]?<Tickets/>:current===pages[2]?<Customers/>:
        current===pages[5]?<ImageAdmin/>:current===pages[6]?<ReviewAdmin/>:<CatalogAdmin crowd={current===pages[4]}/>}
    </main>
  </div>
}

async function request<T>(path:string,init?:RequestInit):Promise<T>{
  const response=await fetch('/api/'+path,{cache:'no-store',...init})
  if(!response.ok) throw new Error(response.status===409?'Dữ liệu đã thay đổi. Hãy tải lại trang trước khi lưu.':
    response.status===401?'Phiên đã hết hạn. Hãy đăng nhập lại.':response.status===403?'Bạn không có quyền quản trị.':
    response.status===400?'Kiểm tra loại vé, mức giá, nguồn và ngày xác minh.':'Không thực hiện được yêu cầu. Vui lòng thử lại.')
  return response.status===204 ? undefined as T : response.json()
}

function useData<T>(path:string){
  const [data,setData]=useState<T>()
  const [error,fail]=useState('')
  const [version,retry]=useState(0)
  useEffect(()=>{
    const abort=new AbortController()
    fail('');setData(undefined)
    request<T>(path,{signal:abort.signal}).then(value=>{if(!abort.signal.aborted)setData(value)})
      .catch(e=>{if(!abort.signal.aborted)fail(e.message)})
    return ()=>abort.abort()
  },[path,version])
  const state=error?<p role="alert">{error} <button onClick={()=>retry(n=>n+1)}>Thử lại</button></p>:
    !data?<Skeleton/>:null
  return {data,state,setData}
}

type Stats={customers:number;trips:number;popular:{id:number;name:string;city:string;trips:number}[]}
function Overview(){
  const {data,state}=useData<Stats>('admin/overview')
  if(!data)return state
  return <>
    <div className="metrics">
      <a href="/admin/customers"><Icon name="users"/>Tài khoản khách hàng<strong>{data.customers.toLocaleString('vi-VN')}</strong><small>Gồm cả tài khoản đã khóa</small></a>
      <div><Icon name="calendar"/>Lịch trình đã lưu<strong>{data.trips.toLocaleString('vi-VN')}</strong><small>Không bao gồm bản xem trước</small></div>
    </div>
    <section className="ranking"><h2>Xếp hạng điểm đến</h2>
    <p>Mỗi lịch trình chỉ tính một lần cho cùng một điểm đến.</p>
    {!data.popular.length?<p className="panel">Chưa có điểm đến trong lịch trình đã lưu.</p>:
    <ol className="rank"><li className="rank-heading" aria-hidden="true"><span>#</span>Địa điểm<i/><strong>Số chuyến</strong></li>{data.popular.map((item,i)=><li key={item.id}>
      <span>{i+1}</span><div>{item.name}<small>{item.city} · #{item.id}</small></div>
      <meter aria-label={item.name} min={0} max={data.popular[0].trips} value={item.trips}/>
      <strong>{item.trips} chuyến</strong></li>)}</ol>}</section>
  </>
}

type Customer={id:number;email:string;displayName:string|null;locked:boolean}
function Customers(){
  const [busy,wait]=useState(false)
  const [message,notify]=useState('')
  const {data,state,setData}=useData<Customer[]>('admin/customers')
  async function change(c:Customer){
    if(!c.locked&&!confirm('Khóa tài khoản '+c.email+' và vô hiệu hóa các phiên đang đăng nhập?'))return
    wait(true);notify('')
    try{
      await request('admin/customers/'+c.id,{method:'PATCH',headers:{'Content-Type':'application/json'},body:JSON.stringify({locked:!c.locked})})
      setData(rows=>rows?.map(row=>row.id===c.id?{...row,locked:!c.locked}:row))
      notify((c.locked?'Đã mở khóa ':'Đã khóa ')+c.email)
    }catch(e){notify((e as Error).message)}finally{wait(false)}
  }
  return <>
    {message&&<p role={message.startsWith("Đã")?"status":"alert"}>{message}</p>}{state}
    {data && <AdminTable rows={data} label="Tìm khách hàng" placeholder="Họ tên, email hoặc ID"
      search={c=>[c.displayName||'Khách hàng',c.email,'#'+c.id]}
      filters={[[ 'Trạng thái',c=>c.locked?'Đã khóa':'Đang hoạt động',['Đang hoạt động','Đã khóa'] ]]}
      sorts={[
        ['Mới nhất',c=>c.id,'desc'],['Cũ nhất',c=>c.id],
        ['Tên A–Z',c=>c.displayName],['Tên Z–A',c=>c.displayName,'desc'],
        ['Email A–Z',c=>c.email],['Email Z–A',c=>c.email,'desc']
      ]}>
      {page=><table className="users"><thead><tr>
      <th>Khách hàng</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
      <tbody>{page.map(c=><tr key={c.id}><td><strong>{c.displayName||'Khách hàng #'+c.id}</strong><small>{c.email}</small></td>
        <td className={c.locked?'locked':'enabled'}>{c.locked?'Đã khóa':'Đang hoạt động'}</td>
        <td><button disabled={busy} onClick={()=>change(c)}><Icon name={c.locked?'unlock':'lock'}/>{c.locked?'Mở khóa':'Khóa'}</button></td></tr>)}</tbody></table>}
    </AdminTable>}
  </>
}

const fareLabels=new Map([['STANDARD','Vé tiêu chuẩn / người lớn'],['CHILD','Vé trẻ em'],['STUDENT','Vé học sinh, sinh viên'],['SENIOR','Vé người cao tuổi']])
const priceTypes={FIXED:'Cố định',FROM:'Giá khởi điểm',FREE:'Miễn phí',VARIABLE:'Tùy dịch vụ',UNKNOWN:'Chưa có giá'}

function Tickets(){
  const {data,state,setData}=useData<Destination[]>('destinations?city='+encodeURIComponent(region.city))
  const editor=useRef<HTMLDialogElement>(null)
  const [id,choose]=useState('')
  const [fare,select]=useState('STANDARD')
  const [busy,wait]=useState(false)
  const [message,notify]=useState('')
  const places=data?.filter(p=>p.geoapifyPlaceId && !['DISH','ROOM','CINEMA'].includes(p.costKind)
    && (!p.price || (p.price.costKind??'ADMISSION')==='ADMISSION'))??[]
  const rows=places.flatMap(p=>[p.price,...(p.otherPrices??[]).filter(t=>!t.costKind || t.costKind==='ADMISSION')].map(t=>({p,t})))
  const place=places.find(p=>p.geoapifyPlaceId===id)
  const expected=fare==='STANDARD'?place?.price:place?.otherPrices?.find(p=>p.fareCode===fare)
  const options=new Map(fareLabels)
  place?.otherPrices?.filter(t=>!t.costKind || t.costKind==='ADMISSION').forEach(t=>{if(t.fareCode)options.set(t.fareCode,t.ticketLabel)})
  async function save(e:FormEvent<HTMLFormElement>){
    e.preventDefault()
    const fields=Object.fromEntries(new FormData(e.currentTarget))
    wait(true);notify('')
    try{
      const updated=await request<Ticket>('admin/tickets',{method:'PUT',headers:{'Content-Type':'application/json'},
        body:JSON.stringify({...fields,amount:fields.priceType==='FREE'?0:Number(fields.amount),geoapifyPlaceId:id,fareCode:fare,expected:expected??null})})
      setData(rows=>rows?.map(p=>p.geoapifyPlaceId!==id?p:fare==='STANDARD'?{...p,price:updated}:
        {...p,otherPrices:[...(p.otherPrices??[]).filter(t=>t.fareCode!==fare),updated]}))
      editor.current?.close()
      notify('Đã lưu giá vé và cập nhật trang chi tiết.')
    }catch(e){notify((e as Error).message)}finally{wait(false)}
  }
  return <>
    {state}
    {data && <>
      {!id && <p role="status">{message}</p>}
      <AdminTable rows={rows} label={'Tìm tại '+region.city} placeholder="Tên, vé hoặc ID Geoapify"
        search={({p,t})=>[p.name,p.geoapifyPlaceId,'#'+p.id,t?.ticketLabel??'Vé tiêu chuẩn',t?.fareCode]}
        filters={[
          ['Hình thức giá',({t})=>priceTypes[t?.priceType??'UNKNOWN'],Object.values(priceTypes)],
          ['Loại vé',({t})=>fareLabels.get(t?.fareCode??'STANDARD')??t!.ticketLabel],
          ['Hiệu lực',({t})=>t?.validity==='EXPIRED'?'Hết hạn':t?.validity==='UPCOMING'?'Chưa áp dụng':t?.checkedAt?'Hiện hành':'Chưa xác minh']
        ]}
        sorts={[
          ['Theo mã',({p})=>p.id],['Tên A–Z',({p})=>p.name],['Tên Z–A',({p})=>p.name,'desc'],
          ['Giá tăng',({t})=>t?.amount],['Giá giảm',({t})=>t?.amount,'desc'],
          ['Xác minh mới nhất',({t})=>t?.checkedAt,'desc'],['Xác minh cũ nhất',({t})=>t?.checkedAt]
        ]}>
      {page=><table className="fares"><thead><tr><th>Địa điểm</th><th>Loại vé</th><th>Giá vé</th><th>Xác minh</th><th>Thao tác</th></tr></thead>
        <tbody>{page.map(({p,t})=>{
            const code=t?.fareCode??'STANDARD'
            return <tr key={p.id+'-'+code}>
              <td><strong>{p.name}</strong><small>#{p.id} · {p.area}</small></td>
              <td>{t?.ticketLabel??'Vé tiêu chuẩn'}</td>
              <td>{ticketLabel(t)}</td>
              <td>{t?.checkedAt?.split('-').reverse().join('/')??'Chưa xác minh'}
                {t && <a className="source" href={t.sourceUrl} target="_blank" rel="noreferrer">Nguồn giá <Icon name="source"/></a>}</td>
              <td><button onClick={()=>{choose(p.geoapifyPlaceId!);select(code);notify('');editor.current?.showModal()}}>
                <Icon name={t?'pen':'plus'}/>{t?'Quản lý vé':'Thêm vé'}</button></td>
            </tr>
        })}</tbody>
      </table>}
      </AdminTable>
      <dialog className="fare-editor" ref={editor} aria-label="Quản lý giá vé" onClose={()=>choose('')} onCancel={e=>{if(busy)e.preventDefault()}}>
        <button className="close-editor" disabled={busy} aria-label="Đóng" onClick={()=>{notify('');editor.current?.close()}}><Icon name="close"/></button>
        {place && <>
          <h2>{place.name}</h2>
          <details><summary>Mã Geoapify · #{place.id}</summary><small>{id}</small></details>
          <label>Chọn loại vé để thêm hoặc sửa<select disabled={busy} value={fare} onChange={e=>{select(e.target.value);notify('')}}>{Array.from(options,([key,label])=><option key={key} value={key}>{label}</option>)}</select></label>
          <p>Giá hiện tại · {ticketLabel(expected??null)}</p>
          <FareForm key={id+fare} ticket={expected} label={options.get(fare)!} clear={()=>notify('')} save={save} busy={busy}/>
          {message&&<p role="alert">{message}</p>}
        </>}
      </dialog>
    </>}
  </>
}

function FareForm({ticket,label,save,busy,clear}:{clear:()=>void;ticket?:Ticket|null;label:string;save:(e:FormEvent<HTMLFormElement>)=>void;busy:boolean}){
  const [type,change]=useState(ticket?.priceType??'FIXED')
  const [amount,setAmount]=useState(ticket?.amount?.toString()??'')
  const today=new Intl.DateTimeFormat('sv-SE',{timeZone:'Asia/Ho_Chi_Minh'}).format(new Date())
  return <Form className="fare" onChange={clear} onSubmit={save}>
    <label>Tên vé<Input name="ticketLabel" required maxLength={180} defaultValue={ticket?.ticketLabel??label}/></label>
    <label>Hình thức giá<Select name="priceType" value={type} onChange={e=>change(e.target.value as Ticket['priceType'])}>
      <option value="FIXED">Cố định</option><option value="FROM">Giá khởi điểm</option><option value="FREE">Miễn phí đã xác nhận</option></Select></label>
    {type!=='FREE'&&<label>Mức giá (VND)<Input name="amount" type="number" required min={1} max={Number.MAX_SAFE_INTEGER} value={amount} onChange={e=>setAmount(e.target.value)}/>
      {Number(amount)>0&&<small>{Number(amount).toLocaleString('vi-VN')} ₫</small>}</label>}
    <label>Đơn vị<Select name="unit" defaultValue={ticket?.unit??'PERSON'}><option value="PERSON">Mỗi người</option><option value="VISIT">Mỗi lượt</option></Select></label>
    <label>Nguồn giá<Input name="sourceUrl" type="url" required maxLength={2048} placeholder="https://" defaultValue={ticket?.sourceUrl}/></label>
    <label>Ngày xác minh<Input type="date" name="checkedAt" min={ticket?.checkedAt??undefined} max={today} required defaultValue={ticket?.checkedAt??''}/></label>
    <button disabled={busy}>{busy?'Đang lưu…':'Lưu giá vé'}</button>
  </Form>
}
