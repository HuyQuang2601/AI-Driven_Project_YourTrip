import { Form, Input, Select, Textarea } from '../../shared/ui/Validation'
import { region, Credit, slides, scope } from '../../shared/config/Region'
import { ActivityPrice, BudgetSummary, type Estimate, type Quote } from './BudgetSummary'
import { Icon } from '../../shared/ui/Icon'
import {useEffect,useRef,useState,type FormEvent} from 'react'

type Preview={id:string;estimate:Estimate;guests:number|null;days:{day:number;total:number|null;activities:{id:number;name:string;quote:Quote}[]}[]}
const vnd=new Intl.NumberFormat('vi-VN',{style:'currency',currency:'VND'})

async function post<T>(path:string,body:unknown):Promise<T> {
  const res=await fetch('/api/'+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})
  if(!res.ok) {
    const error=await res.json().catch(()=>({}))
    throw new Error(error.message || (res.status===401?'Vui lòng đăng nhập lại.':'Không thể xử lý yêu cầu.'))
  }
  return res.json()
}

export function PlanBuilder() {
  const [quiet,setQuiet]=useState(false)
  const [ai,setAI]=useState(true)
  const [budget,setBudget]=useState('')
  const [days,setDays]=useState('3')
  const previewPanel=useRef<HTMLElement>(null)
  const [preview,setPreview]=useState<Preview|null>(null)
  const [busy,setBusy]=useState(false)
  const [message,setMessage]=useState('')
  useEffect(()=>{
    if(preview) previewPanel.current?.focus()
  },[preview])
  async function generate(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const data=new FormData(e.currentTarget)
    setPreview(null);setBusy(true);setMessage('')
    try {
      const common={guests:data.get('guests') ? Number(data.get('guests')) : null,name:data.get('name'),days:Number(days),budget:Number(budget)}
      if(ai) {
        setPreview(await post<Preview>('plans/preview',{...common,quiet,startDate:quiet?data.get('startDate'):null,preferences:data.get('preferences'),demo:data.get('mode')==='demo'}))
      } else {
        const trip=await post<{id:string}>('trips',common)
        location.assign('/trips?id='+encodeURIComponent(trip.id))
      }
    } catch(e){setMessage(e instanceof Error?e.message:'Chưa kết nối được máy chủ.')} finally{setBusy(false)}
  }
  async function confirm() {
    if(!preview)return
    setBusy(true);setMessage('')
    try {
      const trip=await post<{id:string}>('plans/'+preview.id+'/save',{})
      location.assign('/trips?id='+encodeURIComponent(trip.id))
    } catch(e){setMessage(e instanceof Error?e.message:'Lưu thất bại.')} finally{setBusy(false)}
  }
  const progress=preview?"Đang lưu chuyến đi…":ai?"Đang tạo bản xem trước…":"Đang tạo chuyến đi…"
  return <>
    <a className="backlink" href="/trips">← Chuyến đi của bạn</a>
    <h1>Tạo chuyến đi</h1>
    <div className="workspace builder">
      <Form className="panel" onSubmit={generate} onChange={()=>{setPreview(null);setMessage('')}}>
        <fieldset disabled={busy}>
          <legend>Thông tin chuyến đi</legend>
          <p><strong>{region.city}</strong> · {scope}</p>
          <label>Tên chuyến đi<Input name="name" maxLength={180} pattern=".*\S.*" required placeholder={`Ví dụ: Cuối tuần ở ${region.city}`}/></label>
          <div className="pair">
            <label>Số ngày<Input type="number" name="days" min="1" max="365" value={days} onChange={e=>setDays(e.target.value)} required/></label>
            <label>Ngân sách (VND)<Input type="number" name="budget" min="0" max={Number.MAX_SAFE_INTEGER} placeholder="Ví dụ: 3000000" value={budget} onChange={e=>setBudget(e.target.value)} required/></label>
          </div>
          <label>Số khách áp dụng vé người lớn, giá chuẩn (nếu biết)
            <Input type="number" name="guests" min="1" max="2147483647" placeholder="Để trống nếu chưa xác định"/>
            <small>Chỉ nhân giá theo người với số khách. Giá món, phòng và vé phim chưa tính khi thiếu số lượng.</small>
          </label>
          <div className="modes">{[true,false].map(value=>
            <button key={String(value)} type="button" aria-pressed={ai===value} onClick={()=>{setAI(value);setPreview(null);setMessage('')}}>
              <Icon name={value?'stars':'pen'}/>{value?'Lập bằng AI':'Tự lập'}</button>)}</div>
          <div className="ai-options" hidden={!ai}>
            <h2>Gợi ý lịch trình bằng AI</h2>
            <label>Sở thích<Textarea name="preferences" maxLength={500} rows={3} placeholder="Mình thích dạo phố cổ, ăn phở và ghé bảo tàng."/></label>
            <label>Độ đông khu vực<Select name="quiet" value={quiet?'yes':'any'} onChange={e=>setQuiet(e.target.value==='yes')}>
              <option value="any">Không yêu cầu</option><option value="yes">Ưu tiên nơi vắng vẻ</option>
            </Select></label>
            {ai && quiet && <label>Ngày khởi hành<Input type="date" name="startDate" required/>
              <small>Dùng báo cáo tuần hoặc tháng của quản trị viên. Khu vực chưa có báo cáo sẽ được coi là chưa rõ độ đông.</small>
            </label>}
            <label>Nguồn đề xuất<Select name="mode"><option value="ai">Mô hình AI</option><option value="demo">Bản minh họa trên máy</option></Select></label>
          </div>
          {!ai && <p>Bạn sẽ tự thêm hoạt động và chi phí cho từng ngày sau khi tạo chuyến đi.</p>}
          {message && !preview && <p role="alert">{message}</p>}
          <button className="primary" aria-busy={busy}><Icon name={ai?'stars':'plus'}/>{busy?progress:ai?'Tạo bản xem trước':'Tạo chuyến đi'}</button>
        </fieldset>
      </Form>
      <aside ref={previewPanel} tabIndex={-1} className="panel overview">
        {!preview && <><img src={slides[0].image} alt={region.center}/><Credit/></>}
        <h2><Icon name={preview?'calendar':'wallet'}/>{preview?'Bản xem trước':'Ngân sách chuyến đi'}</h2>

        {preview ? <>
          <BudgetSummary estimate={preview.estimate} budget={Number(budget)} guests={preview.guests}/>
          {preview.days.map(d=><section key={d.day} className="preview-day">
            <h3>Ngày {d.day}<small>{d.total==null?'Chưa đủ giá':vnd.format(d.total)}</small></h3>
            <ol>{d.activities.map((a,i)=><li key={i}><span>{a.name}</span><ActivityPrice quote={a.quote}/></li>)}</ol>
          </section>)}
          {message && <p role="alert">{message}</p>}
          <div className="actions"><button className="primary" disabled={busy} aria-busy={busy} onClick={confirm}>{busy?progress:"Xác nhận lưu chuyến"}</button>
            <button disabled={busy} onClick={()=>setPreview(null)}>Hủy</button></div>
        </> : <>
          <div className="cost-row"><span>Ngân sách đặt</span><b>{budget?vnd.format(Number(budget)):'Chưa nhập'}</b></div>
          <div className="cost-row"><span>Bình quân mỗi ngày</span><b>{budget && +days>0?vnd.format(+budget/+days):'—'}</b></div>
          <p role="status">{busy?progress:ai?'AI ưu tiên điểm phù hợp ngân sách và sở thích. Bản xem trước sẽ liệt kê các khoản chưa đủ giá.':'Các khoản chi sẽ được tổng hợp theo ngày.'}</p>
        </>}
      </aside>
    </div>
  </>
}
