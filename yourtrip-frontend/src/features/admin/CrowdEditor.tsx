import { Form, Input, Select } from '../../shared/ui/Validation'
import {useEffect,useState,type FormEvent} from 'react'
type Area={id:number;name:string;city:string}
type Report={areaId:number;period:'WEEK'|'MONTH';start:string;level:'BUSY'|'QUIET';source:string}

function checkPeriod(data:FormData):Record<string,string> {
  const date=new Date(String(data.get('start'))+'T00:00:00Z')
  if(!Number.isFinite(date.getTime()))return {}
  if(data.get('period')==='WEEK')
    return date.getUTCDay()===1?{}:{start:'Tuần phải bắt đầu vào thứ Hai.'}
  return date.getUTCDate()===1?{}:{start:'Tháng phải bắt đầu vào ngày 1.'}
}

export function CrowdEditor({areas}:{areas:Area[]}) {
  const [reports,setReports]=useState<Report[]>([])
  const [message,setMessage]=useState('')
  const [busy,setBusy]=useState(true)
  const [failed,setFailed]=useState(false)
  async function load() {
    const r=await fetch('/api/admin/crowd')
    if(!r.ok)throw new Error('Không tải được dữ liệu độ đông.')
    setReports(await r.json())
  }
  useEffect(()=>{void load().catch(e=>{setFailed(true);setMessage(e.message)}).finally(()=>setBusy(false))},[])
  async function save(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const f=new FormData(e.currentTarget)
    const start=String(f.get('start')),period=f.get('period')
    setBusy(true);setFailed(false);setMessage('')
    try {
      const r=await fetch('/api/admin/crowd',{method:'PUT',headers:{'Content-Type':'application/json'},
        body:JSON.stringify({areaId:Number(f.get('area')),period,start,level:f.get('level'),source:f.get('source')})})
      if(!r.ok)throw new Error('Chưa lưu được. Kiểm tra khu vực, kỳ và quyền quản trị.')
      await load();setMessage('Đã lưu mức độ đông.')
    } catch(e){setFailed(true);setMessage(e instanceof Error?e.message:'Mất kết nối.')}finally{setBusy(false)}
  }
  return <section className="crowd"><Form validate={checkPeriod} onSubmit={save} onChange={()=>{if(failed)setMessage('')}}>
    <label>Khu vực<Select name="area" required>{areas.map(a=><option key={a.id} value={a.id}>{a.city} · {a.name}</option>)}</Select></label>
    <label>Kỳ dữ liệu<Select name="period"><option value="WEEK">Tuần</option><option value="MONTH">Tháng</option></Select></label>
    <label>Ngày đầu kỳ<Input type="date" name="start" required/></label>
    <label>Mức độ đông<Select name="level"><option value="BUSY">Đông đúc</option><option value="QUIET">Vắng vẻ</option></Select></label>
    <label>Nguồn thông tin<Input name="source" required maxLength={250}/></label>
    <button disabled={busy || !areas.length}>Lưu mức độ đông</button></Form>
    <p role={failed?'alert':'status'}>{busy?'Đang xử lý…':message}</p>
    <h2>Báo cáo đã lưu</h2>
    {!busy&&!failed&&!reports.length&&<p className="panel">Chưa có báo cáo độ đông.</p>}
    <ul className="reports">{reports.map(r=><li key={[r.areaId,r.period,r.start].join('-')}>
      <div><strong>{areas.find(a=>a.id===r.areaId)?.name} · {r.level==='BUSY'?'Đông đúc':'Vắng vẻ'}</strong>
      <p>{r.period==='WEEK'?'Tuần':'Tháng'} từ {r.start.split('-').reverse().join('/')} · {r.source}</p></div></li>)}</ul></section>
}
