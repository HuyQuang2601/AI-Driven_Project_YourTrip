import { Skeleton } from '../../shared/ui/Motion'
import {useEffect,useState,useRef} from 'react'
import {AdminTable} from './AdminTable'
import {Form,Input} from '../../shared/ui/Validation'
import type {Destination} from '../places/types'
import {labels,type Review} from '../places/Reviews'

function useRows<T>(path:string){
  const [rows,setRows]=useState<T[]>()
  const [error,fail]=useState('')
  const [busy,wait]=useState(false)
  const [version,retry]=useState(0)
  useEffect(()=>{
    const abort=new AbortController()
    fail('')
    fetch('/api/'+path,{cache:'no-store',signal:abort.signal}).then(async r=>{
      if(!r.ok)throw new Error()
      const list=await r.json()
      if(!abort.signal.aborted)setRows(list)
    }).catch(()=>{if(!abort.signal.aborted)fail('Chưa tải được danh sách.')})
    return ()=>abort.abort()
  },[path,version])
  async function save(endpoint:string,method:string,body:unknown){
    wait(true);fail('')
    try{
      const r=await fetch('/api/admin/'+endpoint,{method,headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})
      if(!r.ok)throw new Error(r.status===409?'Dữ liệu đã thay đổi. Hãy tải lại trước khi sửa.':
        r.status===403?'Bạn không có quyền quản trị.':r.status===401?'Vui lòng đăng nhập lại.':'Không thể lưu. Hãy kiểm tra dữ liệu.')
      return true
    }catch(e){fail(e instanceof Error?e.message:'Mất kết nối.');return false}finally{wait(false)}
  }
  const status=error?<p role="alert">{error} <button type="button" onClick={()=>retry(x=>x+1)}>Tải lại</button></p>:!rows?<Skeleton/>:null
  return {rows,setRows,status,busy,save,fail}
}

export function ImageAdmin(){
  const {rows,setRows,status,busy,save,fail}=useRows<Destination>('destinations')
  const [editing,edit]=useState<Destination>()
  const [preview,show]=useState('')
  const [bad,broken]=useState(false)
  const [message,notify]=useState('')
  const dialog=useRef<HTMLDialogElement>(null)
  useEffect(()=>{if(editing)dialog.current?.showModal()},[editing])
  async function change(p:Destination,data?:FormData){
    if(!data&&!confirm('Gỡ ảnh quản trị của '+p.name+'?'))return
    const field=(key:string)=>String(data?.get(key)??'').trim()
    const image=data?{imageUrl:field('imageUrl'),sourceUrl:field('sourceUrl'),credit:field('credit'),license:field('license'),licenseUrl:field('licenseUrl')}:null
    if(await save('images/'+p.id,'PUT',{image,expected:p.adminImage??null})){
      setRows(old=>old?.map(x=>x.id===p.id?{...x,adminImage:image}:x))
      notify((image?'Đã lưu ảnh cho ':'Đã gỡ ảnh của ')+p.name)
      dialog.current?.close()
    }
  }
  return <>
    {!editing&&status}<p role="status">{message}</p>
    {rows&&<AdminTable rows={rows} busy={busy} label="Tìm địa điểm" placeholder="Tên, khu vực hoặc ID" search={p=>[p.name,p.area,p.geoapifyPlaceId,'#'+p.id]}
      filters={[[ 'Ảnh quản trị',p=>p.adminImage?'Đã có ảnh':'Chưa có ảnh'],['Nhóm',p=>p.category]]}
      sorts={[[ 'Tên A–Z',p=>p.name],['Mới nhất',p=>p.id,'desc']]}>
      {page=><table><thead><tr><th>Địa điểm</th><th>Ảnh quản trị</th><th>Ghi công</th><th>Thao tác</th></tr></thead>
      <tbody>{page.map(p=><tr key={p.id}><td><strong>{p.name}</strong><small>#{p.id} · {p.address||p.area}</small></td>
        <td>{p.adminImage?<img className="admin-thumb" src={p.adminImage.imageUrl??''} loading="lazy" referrerPolicy="no-referrer" alt={p.name}/>:'Tự động'}</td>
        <td>{p.adminImage?<><a href={p.adminImage.sourceUrl??''} target="_blank" rel="noreferrer">{p.adminImage.credit} ↗</a><small>{p.adminImage.license}</small></>:'—'}</td>
        <td><button onClick={()=>{fail('');notify('');show(p.adminImage?.imageUrl??'');broken(false);edit(p)}}>{p.adminImage?'Sửa ảnh':'Thêm ảnh'}</button></td></tr>)}</tbody></table>}
    </AdminTable>}
    <dialog className="fare-editor" ref={dialog} aria-label="Ảnh địa điểm" onCancel={e=>{if(busy)e.preventDefault()}} onClose={()=>edit(undefined)}>
      {editing&&<Form key={editing.id} validate={data=>{
        const errors:Record<string,string>={}
        for(const key of ['imageUrl','sourceUrl','licenseUrl']){
          const url=String(data.get(key)??'')
          if(url&&(!url.startsWith('https://')||/[?&](api[_-]?key|key|access_token)=/i.test(url)))errors[key]='Cần URL HTTPS công khai, không chứa khóa truy cập.'
        }
        if(bad && preview===data.get('imageUrl'))errors.imageUrl='Không tải được ảnh. Hãy kiểm tra URL.'
        return errors
      }} onSubmit={e=>void change(editing,new FormData(e.currentTarget))}>
        <h2>{editing.name} · #{editing.id}</h2>
        <label>URL ảnh trực tiếp<Input name="imageUrl" type="url" required maxLength={2048} value={preview} onChange={e=>{show(e.target.value);broken(false)}}/></label>
        {preview.startsWith('https://')&&!bad&&!/[?&](api[_-]?key|key|access_token)=/i.test(preview)&&<img key={preview} className="admin-preview" src={preview} alt="Xem trước" referrerPolicy="no-referrer" onError={()=>broken(true)}/>}
        <label>Tác giả hoặc đơn vị sở hữu<Input name="credit" required maxLength={200} defaultValue={editing.adminImage?.credit??''}/></label>
        <label>URL nguồn ảnh<Input name="sourceUrl" required type="url" maxLength={2048} defaultValue={editing.adminImage?.sourceUrl??''}/></label>
        <label>Giấy phép hoặc quyền sử dụng<Input name="license" required maxLength={150} defaultValue={editing.adminImage?.license??''}/></label>
        <label>URL giấy phép (tùy chọn)<Input name="licenseUrl" type="url" maxLength={2048} defaultValue={editing.adminImage?.licenseUrl??''}/></label>
        {status}<div className="actions"><button className="primary" disabled={busy}>Lưu ảnh</button>
        {editing.adminImage&&<button type="button" disabled={busy} onClick={()=>void change(editing)}>Gỡ ảnh</button>}
        <button type="button" disabled={busy} onClick={()=>dialog.current?.close()}>Hủy</button></div>
      </Form>}
    </dialog>
  </>
}

export function ReviewAdmin(){
  const {rows,setRows,status,busy,save}=useRows<Review>('admin/reviews')
  async function moderate(r:Review,state:'APPROVED'|'HIDDEN'){
    if(await save('reviews/'+r.id,'PATCH',{status:state,revision:r.revision}))
      setRows(old=>old?.map(x=>x.id===r.id?{...r,status:state,revision:r.revision+1}:x))
  }
  return <>{status}{rows&&<AdminTable rows={rows} busy={busy} label="Tìm đánh giá" placeholder="Địa điểm, khách hàng hoặc nhận xét"
    search={r=>[r.name,r.destination,r.comment,'#'+r.destinationId]} filters={[[ 'Trạng thái',r=>labels[r.status]],['Số sao',r=>r.stars+' sao']]}
    sorts={[[ 'Mới cập nhật',r=>r.updated,'desc'],['Điểm cao',r=>r.stars,'desc'],['Điểm thấp',r=>r.stars]]}>
    {page=><table><thead><tr><th>Địa điểm</th><th>Khách hàng</th><th>Đánh giá</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
      <tbody>{page.map(r=><tr key={r.id}><td>{r.destination}<small>#{r.destinationId}</small></td>
        <td>{r.name}<small>{new Date(r.updated).toLocaleDateString('vi-VN')}</small></td>
        <td><b>{r.stars} / 5</b><div className="review-copy">{r.comment||'Không có nhận xét'}</div></td>
        <td>{labels[r.status]}</td><td><div className="actions">
        {r.status!=='APPROVED'&&<button disabled={busy} onClick={()=>void moderate(r,'APPROVED')}>Duyệt</button>}
        {r.status!=='HIDDEN'&&<button disabled={busy} onClick={()=>void moderate(r,'HIDDEN')}>Ẩn</button>}
        </div></td></tr>)}</tbody></table>}
  </AdminTable>}</>
}
