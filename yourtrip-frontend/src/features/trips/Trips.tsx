import { Skeleton, captureRows } from '../../shared/ui/Motion'
import { Form, Input, Select } from '../../shared/ui/Validation'
import { region } from '../../shared/config/Region'
import { ActivityPrice, BudgetSummary, type Estimate, type Quote } from './BudgetSummary'
import { ticketLabel } from '../places/TicketPrice'
import { Icon } from '../../shared/ui/Icon'
import { PlanBuilder } from './PlanBuilder'
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import type { Destination } from '../places/types'

type Day = { number: number; total: string|null; activities: {id:number; name:string; city:string; open:boolean; quote:Quote; cost:number|null}[]; expenses:{id:number; label:string; amount:number}[] }
type Trip = { id:string; name:string; budget:number; estimate:Estimate; guests:number|null; days:Day[]; total:string|null; remaining:string|null }
type Saved = Pick<Trip, 'id'|'name'>
const currency = new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND'})
const format = (n:number|string|bigint) => currency.format(BigInt(n))
function knownCosts(day:Day) {
  return day.activities.reduce((sum,item)=>item.cost==null?sum:sum+BigInt(item.cost),0n)
    +day.expenses.reduce((sum,x)=>sum+BigInt(x.amount),0n)
}
const tripUrl = (id:string) => '/trips?id=' + encodeURIComponent(id)

async function api<T>(path:string, method='GET', body?:unknown): Promise<T> {
  const response = await fetch('/api/'+path,{method,headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})
  if (!response.ok) throw new Error(response.status===409 ? 'Điểm đến đã đóng hoặc không còn trong danh mục.' :
    response.status===404 ? 'Không tìm thấy chuyến đi hoặc hoạt động.' : 'Chưa thực hiện được. Hãy kiểm tra dữ liệu và thử lại.')
  return response.json()
}

function SavedTrip({summary}: {summary:Saved}) {
  const item=useRef<HTMLLIElement>(null)
  const [info,setInfo]=useState('')
  useEffect(()=>{
    // The summary endpoint exposes only the ID and name. Load details for visible trips.
    const controller=new AbortController()
    if(!window.IntersectionObserver)return
    const observer=new IntersectionObserver(entries=>{
      if (!entries.some(entry=>entry.isIntersecting)) return
      observer.disconnect()
      fetch('/api/trips/'+encodeURIComponent(summary.id),{signal:controller.signal})
        .then(async response=>{
          if (!response.ok) return
          const data:Trip=await response.json()
          setInfo(data.days.length+' ngày · '+format(data.budget))
        }).catch(()=>{ /* Keep the link usable if supplementary data is unavailable. */ })
    })
    if(item.current) observer.observe(item.current)
    return ()=>{controller.abort();observer.disconnect()}
  },[summary.id])
  return <li ref={item}><a href={tripUrl(summary.id)}><Icon name="calendar"/>
    <strong>{summary.name}<small>{info || 'Mở lịch trình'}</small></strong><Icon name="arrow"/></a></li>
}

export function Trips() {
  const id = new URLSearchParams(location.search).get('id')
  const [notice,setNotice]=useState('')
  const [trip,setTrip] = useState<Trip>()
  const animateRows=useRef<(() => void) | undefined>(undefined)
  useLayoutEffect(()=>{
    animateRows.current?.()
    animateRows.current=undefined
  },[trip])
  const [saved,setSaved] = useState<Saved[]>([])
  const [places,setPlaces] = useState<Destination[]>([])
  const [busy,setBusy] = useState(true)
  const [creating,setCreating] = useState(location.hash==='#ai')
  const [placesError,setPlacesError] = useState(false)
  const [formError,setFormError]=useState<{path:string;message:string}>()
  const [error,setError] = useState('')
  useEffect(()=>{
    function navigate(){ setCreating(location.hash==='#ai'); window.scrollTo(0,0) }
    window.addEventListener('hashchange',navigate)
    return ()=>window.removeEventListener('hashchange',navigate)
  },[])
  useEffect(() => {
    if (creating && !id) return
    let active = true
    setBusy(true)
    setError('')
    if (id) {
      api<Destination[]>('destinations').then(list=>{if(active)setPlaces(list.filter(p=>p.open))})
        .catch(()=>{if(active)setPlacesError(true)})
    }
    const request=id ? api<Trip>('trips/'+encodeURIComponent(id)).then(data=>{if(active)setTrip(data)})
      : api<Saved[]>('trips').then(data=>{if(active)setSaved(data)})
    request.catch(e=>{if(active)setError(e.message)}).finally(()=>{if(active)setBusy(false)})
    return () => {active=false}
  },[id,creating])

  async function save(path:string, method:string, body?:unknown, form?:HTMLFormElement) {
    setBusy(true);setError('');setFormError(undefined);setNotice('')
    try {
      const data = await api<Trip>(path,method,body)
      animateRows.current=captureRows()
      setTrip(data)
      const day=path.split('/')[3]
      const item=path.includes('/activities')?'hoạt động':'khoản chi'
      const action=method==='DELETE'?'xóa':method==='PATCH'?'sắp xếp lại':'thêm'
      setNotice('Đã '+action+' '+item+' cho ngày '+day+'.')
      form?.reset()
    } catch(e) {
      const message=e instanceof Error?e.message:'Mất kết nối.'
      if(form)setFormError({path,message})
      else setError(message)
    } finally {setBusy(false)}
  }

  useEffect(()=>{
    if(error) document.querySelector('.planner [role=alert]')?.scrollIntoView({block:'nearest'})
  },[error])

  if(creating && !id) return <main className="planner"><PlanBuilder/></main>
  return <main className="planner">
    {id && <a className="backlink" href="/trips">← Chuyến đi của bạn</a>}
    <div className="page-title"><h1>{trip?.name ?? (id ? 'Lịch trình' : 'Chuyến đi của bạn')}</h1>
      {!id && <a className="primary" href="/trips#ai"><Icon name="plus"/>Tạo chuyến đi</a>}
    </div>
    {error && <p role="alert">{error} <button onClick={()=>location.reload()}>Tải lại</button></p>}
    {busy && !trip && <Skeleton/>}
    {!id && !busy && !error && (saved.length ? <ul className="saved">{saved.map(t=>
      <SavedTrip key={t.id} summary={t}/>)}</ul>
      : <section className="empty"><Icon name="compass"/><h2>Bạn chưa có chuyến đi nào</h2>
        <p>Tạo chuyến đi đầu tiên hoặc khám phá các điểm đến ở {region.city}.</p><a href="/explore">Khám phá điểm đến →</a></section>)}
    {trip && <div className="sr-only" aria-live="polite">{notice}</div>}
    {trip && <div className="workspace itinerary" aria-busy={busy}>
      <aside className="panel overview">
        <h2><Icon name="wallet"/>Ngân sách · {trip.days.length} ngày</h2>
        <BudgetSummary estimate={trip.estimate} budget={trip.budget} guests={trip.guests}/>
      </aside>
      <div>
      {placesError && <p role="alert">Chưa tải được danh mục điểm đến. <button onClick={()=>location.reload()}>Thử lại</button></p>}
      {trip.days.map(day=>{
        const base='trips/'+trip.id+'/days/'+day.number
        return <section key={day.number} className="panel trip-day"><div className="day-title"><h2>Ngày {day.number}</h2><strong>{day.total == null ? 'Đã biết · '+format(knownCosts(day)) : format(day.total)}</strong></div>
          {day.activities.length===0 && <p>Chưa có hoạt động.</p>}
          <ol>{day.activities.map((a,i)=><li data-row key={a.id}><div><strong>{i+1}. {a.name}</strong>{!a.open && ' · Đã đóng'}<ActivityPrice quote={a.quote}/></div>
            <div className="actions">{[-1,1].map(d=><button key={d} disabled={busy||i+d<0||i+d>=day.activities.length}
              onClick={()=>void save(base+'/activities/'+a.id,'PATCH',{direction:d})}>{d<0?'Lên':'Xuống'}</button>)}
            <button disabled={busy} onClick={()=>void save(base+'/activities/'+a.id,'DELETE')}>Xóa hoạt động</button></div></li>)}</ol>
          <Form onChange={()=>setFormError(undefined)}
            serverErrors={formError?.path===base+'/activities'?{place:formError.message}:undefined}
            onSubmit={e=>{e.preventDefault();void save(base+'/activities','POST',{destinationId:Number(new FormData(e.currentTarget).get('place'))},e.currentTarget)}}>
            <label>Điểm đến quanh {region.center}<Select name="place" required defaultValue=""><option disabled value="">Chọn điểm đến</option>{places.map(p=><option key={p.id} value={p.id}>{p.name} · {p.price ? ticketLabel(p.price) : p.costConfirmed && p.estimatedVnd!=null ? format(p.estimatedVnd) : ticketLabel(null,p.costKind)}</option>)}</Select></label>
            <button className="primary" disabled={busy||!places.length}>Thêm hoạt động</button></Form>
          <h3>Khoản chi khác</h3><ul>{day.expenses.map(x=><li data-row key={x.id}>{x.label} · {format(x.amount)}
            <button disabled={busy} onClick={()=>void save(base+'/expenses/'+x.id,'DELETE')}>Xóa khoản chi</button></li>)}</ul>
          <Form onChange={()=>setFormError(undefined)} onSubmit={e=>{e.preventDefault();const f=e.currentTarget;const d=new FormData(f);void save(base+'/expenses','POST',{label:d.get('label'),amount:Number(d.get('amount'))},f)}}>
            <label>Tên khoản chi<Input name="label" maxLength={160} required placeholder="Ví dụ: di chuyển" /></label>
            <label>Số tiền (VND)<Input type="number" min="0" max={Number.MAX_SAFE_INTEGER} name="amount" required /></label>
            <button className="primary" disabled={busy}>Thêm khoản chi</button></Form>
          {formError?.path===base+'/expenses'&&<p role="alert">{formError.message}</p>}
        </section>
      })}</div></div>}
  </main>
}
