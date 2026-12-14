import { Credit, slides } from './Region'
import { Icon } from './Icon'
import { useEffect, useState, type FormEvent, type ReactNode } from 'react'

type User = { email:string; role:'CUSTOMER'|'ADMIN' }

export function Account({children, admin, required}:{children:ReactNode; admin:boolean; required:boolean}) {
  const [menu,setMenu] = useState(false)
  const [user,setUser] = useState<User|null>(null)
  const [loading,setLoading] = useState(true)
  const [register,setRegister] = useState(false)
  const [message,setMessage] = useState('')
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
    const body=JSON.stringify({email:data.get('email'),password:data.get('password')})
    const options={method:'POST',headers:{'Content-Type':'application/json'},body}
    setBusy(true);setMessage('')
    try {
      if(register) {
        const r=await fetch('/api/auth/register',options)
        if(!r.ok) throw new Error(r.status===409?'Email đã được đăng ký.':'Kiểm tra email và mật khẩu (8–128 ký tự).')
        setRegister(false)
      }
      const r=await fetch('/api/auth/login',options)
      if(!r.ok) throw new Error('Email hoặc mật khẩu chưa đúng.')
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
  const emailError=message.startsWith('Email đã')
  const explore = location.pathname.replace(/\/$/, '') === '/explore'
  const home = !required && !explore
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
  if(loading) return <>{header}<main role="status">Đang tải…</main></>
  if(required && !user) return <>{header}<main className="auth-layout"><div className="auth-photo"><Credit slide={slides[1]}/></div><div className="auth-panel">
    <p className="eyebrow">Tài khoản YourTrip</p><h1>{register?'Đăng ký tài khoản':'Đăng nhập'}</h1><p>{register?'Tạo tài khoản để lưu và quản lý các chuyến đi.':'Đăng nhập để tiếp tục lên lịch chuyến đi.'}</p><form onSubmit={submit}>
      <label>Email<input type="email" name="email" required maxLength={254} autoComplete="email" aria-invalid={emailError} aria-describedby={emailError?'email-error':undefined}/></label>
      {emailError && <p id="email-error" role="alert">{message}</p>}
      <label>Mật khẩu<input type="password" name="password" required minLength={register?8:1} maxLength={128} autoComplete={register?'new-password':'current-password'} aria-describedby={message && !emailError?'auth-error':undefined}/></label>
      {register && <small>Mật khẩu từ 8 đến 128 ký tự.</small>}
      {message && !emailError && <p id="auth-error" role="alert">{message}</p>}
      <button className="primary" disabled={busy}>{busy?'Đang xử lý…':register?'Tạo tài khoản':'Đăng nhập'}</button></form>
    <button disabled={busy} onClick={()=>{setRegister(!register);setMessage('')}}>{register?'Đã có tài khoản? Đăng nhập':'Đăng ký tài khoản mới'}</button>
    </div></main></>
  return <>{header}
    {message && <p className="connection" role="alert">{message}</p>}
    {admin && user?.role!=='ADMIN'?<main><h1>Chỉ dành cho quản trị viên</h1><a href="/trips">Chuyến đi của tôi</a></main>:children}</>
}
