import {useEffect,useState,type FormEvent} from 'react'
type Area={id:number;name:string;city:string}
type Report={areaId:number;period:'WEEK'|'MONTH';start:string;level:'BUSY'|'QUIET';source:string}

export function CrowdEditor({areas}:{areas:Area[]}) {
  const [reports,setReports]=useState<Report[]>([])
  const [message,setMessage]=useState('')
  const [busy,setBusy]=useState(false)
  async function load() {
    const r=await fetch('/api/admin/crowd')
    if(!r.ok)throw new Error('Không tải được dữ liệu độ đông.')
    setReports(await r.json())
  }
  useEffect(()=>{void load().catch(e=>setMessage(e.message))},[])
  async function save(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const f=new FormData(e.currentTarget)
    const start=String(f.get('start')),period=f.get('period')
    const date=new Date(start+'T00:00:00Z')
    if(period==='WEEK'?date.getUTCDay()!==1:date.getUTCDate()!==1) {
      setMessage(period==='WEEK'?'Tuần bắt đầu vào thứ Hai.':'Tháng bắt đầu vào ngày 1.');return
    }
    setBusy(true);setMessage('')
    try {
      const r=await fetch('/api/admin/crowd',{method:'PUT',headers:{'Content-Type':'application/json'},
        body:JSON.stringify({areaId:Number(f.get('area')),period,start,level:f.get('level'),source:f.get('source')})})
      if(!r.ok)throw new Error('Chưa lưu được. Kiểm tra khu vực, kỳ và quyền quản trị.')
      await load();setMessage('Đã lưu mức độ đông.')
    } catch(e){setMessage(e instanceof Error?e.message:'Mất kết nối.')}finally{setBusy(false)}
  }
  return <section className="crowd"><h2>Độ đông theo khu vực</h2><form onSubmit={save}>
    <label>Khu vực<select name="area" required>{areas.map(a=><option key={a.id} value={a.id}>{a.city} · {a.name}</option>)}</select></label>
    <label>Kỳ dữ liệu<select name="period"><option value="WEEK">Tuần</option><option value="MONTH">Tháng</option></select></label>
    <label>Ngày đầu kỳ<input type="date" name="start" required/></label>
    <label>Mức độ đông<select name="level"><option value="BUSY">Đông đúc</option><option value="QUIET">Vắng vẻ</option></select></label>
    <label>Nguồn thông tin<input name="source" required maxLength={250}/></label>
    <button disabled={busy || !areas.length}>Lưu mức độ đông</button></form>
    <p role="status">{message}</p><ul className="reports">{reports.map(r=><li key={[r.areaId,r.period,r.start].join('-')}>
      <div><strong>{areas.find(a=>a.id===r.areaId)?.name} · {r.level==='BUSY'?'Đông đúc':'Vắng vẻ'}</strong>
      <p>{r.period==='WEEK'?'Tuần':'Tháng'} từ {r.start} · {r.source}</p></div></li>)}</ul></section>
}
