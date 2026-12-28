import { Skeleton } from '../../shared/ui/Motion'
import { Form, Input } from '../../shared/ui/Validation'
import { Admin } from '../admin/AdminLayout'
import { Credit, slides } from '../../shared/config/Region'
import { Icon } from '../../shared/ui/Icon'
import { useEffect, useState, type FormEvent, type ReactNode } from 'react'

type User = { email:string; role:'CUSTOMER'|'ADMIN' }

export function Account({children, admin, required, route}:{route:string; children:ReactNode; admin:boolean; required:boolean}) {
  const [menu,setMenu] = useState(false)
  const [user,setUser] = useState<User|null>(null)
  const [loading,setLoading] = useState(true)
  const [register,setRegister] = useState(false)
  const [message,setMessage] = useState('')
  const [invalid,setInvalid] = useState<'email'|'password'>()
  const [busy,setBusy] = useState(false)
  useEffect(()=>{
    fetch('/api/auth/me').then(async r=>{
      if(r.ok) setUser(await r.json())
      else if(r.status!==401) throw new Error()
    }).catch(()=>setMessage('Chưa kết nối được máy chủ.')).finally(()=>setLoading(false))
  },[])
  async function submit(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const data=new FormData(e.currentTarget)
    const body=JSON.stringify({name:data.get('name'),email:data.get('email'),password:data.get('password')})
    const options={method:'POST',headers:{'Content-Type':'application/json'},body}
    setBusy(true);setMessage('');setInvalid(undefined)
    try {
      if(register) {
        const r=await fetch('/api/auth/register',options)
        if(r.status===409){setInvalid('email');throw new Error('Email đã được đăng ký.')}
        if(!r.ok)throw new Error('Chưa thể đăng ký tài khoản. Vui lòng thử lại.')
        setRegister(false)
      }
      const r=await fetch('/api/auth/login',options)
      if(r.status===403){setInvalid('email');throw new Error('Tài khoản đã bị khóa. Vui lòng liên hệ quản trị viên.')}
      if(r.status===401){setInvalid('password');throw new Error('Email hoặc mật khẩu chưa đúng.')}
      if(!r.ok)throw new Error('Chưa thể đăng nhập. Vui lòng thử lại.')
      setUser(await r.json())
    } catch(e) {setMessage(e instanceof Error?e.message:'Chưa kết nối được máy chủ.')}
    finally {setBusy(false)}
  }
  async function logout() {
    setBusy(true)
    try {
      const r=await fetch('/api/auth/logout',{method:'POST',headers:{'Content-Type':'application/json'},body:'{}'})
      if(!r.ok) throw new Error()
      location.assign('/')
    } catch {setMessage('Đăng xuất chưa thành công.');setBusy(false)}
  }
  const explore = location.pathname.replace(/\/$/, '') === '/explore'
  const home = !required && !explore
  useEffect(()=>{
    if(!menu)return
    const close=(e:Event)=>{
      if(e.target instanceof Element && !e.target.closest('#menu-toggle,#nav'))setMenu(false)
    }
    const desktop=matchMedia('(min-width:791px)')
    const reset=()=>setMenu(false)
    desktop.addEventListener('change',reset)
    document.addEventListener('pointerdown',close)
    document.addEventListener('focusin',close)
    return ()=>{
      desktop.removeEventListener('change',reset)
      document.removeEventListener('pointerdown',close)
      document.removeEventListener('focusin',close)
    }
  },[menu])
  const header = <header className="mast" onKeyDown={e=>{if(e.key==='Escape'){setMenu(false);document.getElementById('menu-toggle')?.focus()}}}><div className="mast-inner">
    <a className="brand" href="/" aria-label="YourTrip · Trang chủ"><Icon name="compass"/>Your<span>Trip</span></a>
    <button id="menu-toggle" aria-label={menu?'Đóng menu':'Mở menu'} aria-expanded={menu} aria-controls="nav" onClick={()=>setMenu(!menu)}><Icon name={menu?'close':'menu'}/></button>
    <nav id="nav" className={menu?'expanded':''} aria-label="Điều hướng chính">
      <a aria-current={home?'page':undefined} href="/">Trang chủ</a>
      <a aria-current={explore?'page':undefined} href="/explore">Khám phá</a>
      <a aria-current={required&&!admin?'page':undefined} href="/trips">Chuyến đi</a>
      {user?.role==='ADMIN' && <a aria-current={admin?'page':undefined} href="/admin">Quản trị</a>}</nav>
    {user ? <button className="session" title={user.email} disabled={busy} onClick={()=>void logout()}>Đăng xuất</button>
      : <a className="session" href="/trips"><Icon name="user"/>Đăng nhập</a>}
  </div></header>
  if(loading) return <>{header}<main><Skeleton/></main></>
  if(required && !user) return <>{header}<main className="auth-layout"><div className="auth-photo"><Credit slide={slides[1]}/></div><div className="auth-panel">
    <p className="eyebrow">Tài khoản YourTrip</p><h1>{register?'Đăng ký tài khoản':'Đăng nhập'}</h1><p>{register?'Tạo tài khoản để lưu và quản lý các chuyến đi.':'Đăng nhập để tiếp tục lên lịch chuyến đi.'}</p><Form key={register?'register':'login'} onSubmit={submit} onChange={()=>setMessage('')}
      serverErrors={invalid&&message?{[invalid]:message}:undefined}>
      {register && <label>Họ tên (tùy chọn)<Input name="name" maxLength={120} autoComplete="name"/></label>}
      <label>Email<Input type="email" name="email" required maxLength={254} autoComplete="email"/></label>
      <label>Mật khẩu<Input type="password" name="password" required minLength={register?8:1} maxLength={128} autoComplete={register?'new-password':'current-password'}/></label>
      {!invalid&&message&&<p role="alert">{message}</p>}
      {register && <small>Mật khẩu từ 8 đến 128 ký tự.</small>}
      <button className="primary" aria-busy={busy} disabled={busy}>{busy?'Đang xử lý…':register?'Tạo tài khoản':'Đăng nhập'}</button></Form>
    <button disabled={busy} onClick={()=>{setRegister(!register);setMessage('')}}>{register?'Đã có tài khoản? Đăng nhập':'Đăng ký tài khoản mới'}</button>
    </div></main></>
  if(admin && user?.role==='ADMIN') return <Admin route={route} email={user.email} logout={logout} busy={busy} message={message}/>
  return <>{header}
    {message && <p className="connection" role="alert">{message}</p>}
    {admin && user?.role!=='ADMIN'?<main><h1>Chỉ dành cho quản trị viên</h1><a href="/trips">Chuyến đi của tôi</a></main>:children}</>
}
