import {useEffect,useState} from 'react'
import type { Place } from './types'
import {Form,Select,Textarea} from '../../shared/ui/Validation'
import './community.css'

export type Review={id:number;name:string;stars:number;comment:string;status:'PENDING'|'APPROVED'|'HIDDEN';revision:number;mine:boolean;destination:string;destinationId:number;updated:string}
export const labels={PENDING:'Chờ duyệt',APPROVED:'Đã duyệt',HIDDEN:'Đã ẩn'}
type Thread={role:string;reviews:Review[];rating:Place['rating']}

export function Reviews({id,update}:{id:number;update:(value:Place['rating'])=>void}){
  const [thread,set]=useState<Thread>()
  const [version,reload]=useState(0)
  const [busy,wait]=useState(false)
  const [error,fail]=useState('')
  const url='/api/destinations/'+id+'/reviews'
  useEffect(()=>{
    const abort=new AbortController()
    fail('')
    fetch(url,{signal:abort.signal,cache:'no-store'}).then(async r=>{
      if(!r.ok)throw new Error()
      const data:Thread=await r.json()
      if(!abort.signal.aborted){set(data);update(data.rating)}
    }).catch(()=>{if(!abort.signal.aborted)fail('Chưa tải được đánh giá.')})
    return ()=>abort.abort()
  },[url,version,update])
  const mine=thread?.reviews.find(row=>row.mine)
  async function submit(data?:FormData){
    if(!data&&!confirm('Xóa đánh giá của bạn tại địa điểm này?'))return
    wait(true);fail('')
    try{
      const r=await fetch(url+'/me',{method:data?'PUT':'DELETE',headers:{'Content-Type':'application/json'},
        body:data?JSON.stringify({stars:Number(data.get('stars')),comment:data.get('comment')}):undefined})
      if(!r.ok)throw new Error(r.status===401?'Hãy đăng nhập lại.':'Không thể cập nhật đánh giá.')
      set(undefined);reload(x=>x+1)
    }catch(e){fail(e instanceof Error?e.message:'Mất kết nối.')}finally{wait(false)}
  }
  return <div className="community">
    <h4>Đánh giá trên YourTrip</h4>
    {error && <p role="alert">{error} {!thread&&<button onClick={()=>reload(x=>x+1)}>Thử lại</button>}</p>}
    {!thread&&!error&&<small>Đang tải đánh giá…</small>}
    {thread&&<>
      {thread.role==='GUEST'&&<a href={'/explore?review='+id}>Đăng nhập để viết đánh giá</a>}
      {thread.role==='CUSTOMER'&&<Form onSubmit={e=>void submit(new FormData(e.currentTarget))}>
        <label>Điểm của bạn<Select name="stars" required defaultValue={mine?.stars??''}>
          <option disabled value="">Chọn số sao</option>
          {[5,4,3,2,1].map(n=><option key={n} value={n}>{n} sao</option>)}
        </Select></label>
        <label>Nhận xét (tùy chọn)<Textarea name="comment" rows={3} maxLength={1000} defaultValue={mine?.comment}/></label>
        <small role="status">{mine?labels[mine.status]+' · ':''}Đánh giá mới hoặc đã sửa sẽ chờ duyệt trước khi công khai.</small>
        <div className="actions"><button disabled={busy} aria-busy={busy} className="primary">{mine?'Cập nhật đánh giá':'Gửi đánh giá'}</button>
          {mine&&<button disabled={busy} type="button" onClick={()=>void submit()}>Xóa đánh giá</button>}</div>
      </Form>}
      {thread.reviews.filter(r=>r.status==='APPROVED').map(r=><div className="feedback" key={r.id}>
        <b>{r.name}{r.mine?' (bạn)':''} · {r.stars} ★</b> <small>{new Date(r.updated).toLocaleDateString('vi-VN')}</small>
        {r.comment&&<p>{r.comment}</p>}
      </div>)}
    </>}
  </div>
}
