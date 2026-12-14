import { region, Credit } from './Region'
import { GeoPlaces } from './GeoPlaces'
import { useState } from 'react'
import { createRoot } from 'react-dom/client'
import { Account } from './Account'
import { Admin } from './Admin'
import { Trips } from './Trips'
import './style.css'
import { photos, useDestinations } from './Destinations'
import { PlaceCard, type Ticket } from './PlaceDetails'
import { Home } from './Home'

export interface Destination {
  id: number
  name: string
  city: string
  areaId: number
  interest: string
  area: string
  category: string
  estimatedVnd: number | null
  costConfirmed: boolean
  geoapifyPlaceId: string | null
  price: Ticket | null
  otherPrices?: Ticket[]
  open: boolean
}

function Catalog() {
  const [local,setLocal] = useState(false)
  return <main className="catalog">
    <section className="coast-hero">
      <div><p className="eyebrow">Miền Bắc · Việt Nam</p>
        <h1>Khám phá {region.city}</h1></div>
      <a className="primary" href="/trips#ai">Lên lịch chuyến đi <span aria-hidden="true">→</span></a>
    </section>
    <Credit/>
    <div className="switcher">
      <button aria-pressed={!local} onClick={()=>setLocal(false)}>Quanh {region.city}</button>
      <button aria-pressed={local} onClick={()=>setLocal(true)}>Danh mục điểm đến</button>
    </div>
    {local ? <Directory/> : <GeoPlaces/>}
  </main>
}

function Directory() {
  const { places, status, retry } = useDestinations()
  const [city, setCity] = useState(region.city)
  const [interest, setInterest] = useState('')
  const [category, setCategory] = useState('')

  const visible = places.filter(p => (!city || p.city === city) && (!category || p.category === category) && (!interest || p.interest === interest))
  return <>
      <div className="section-title"><h2>Danh mục điểm đến</h2>
        {status === 'ready' && <span aria-live="polite">{visible.length} điểm đến</span>}</div>
      <section className="filters" aria-label="Bộ lọc">
        <label>Thành phố<select value={city} onChange={e => setCity(e.target.value)}>
          <option value="">Tất cả thành phố</option>
          {[...new Set([region.city,...places.map(p => p.city)])].map(s => <option key={s}>{s}</option>)}
        </select></label>
        <label>Nhóm hoạt động<select value={category} onChange={e => setCategory(e.target.value)}>
          <option value="">Tất cả hoạt động</option>
          {[...new Set(places.map(p => p.category))].map(s => <option key={s}>{s}</option>)}
        </select></label>
        <label>Sở thích<select value={interest} onChange={e => setInterest(e.target.value)}>
          <option value="">Tất cả sở thích</option>
          {[...new Set(places.map(p => p.interest))].map(s => <option key={s}>{s}</option>)}
        </select></label>
        {(city || category || interest) && <button className="reset" onClick={()=>{setCity('');setCategory('');setInterest('')}}>Xóa bộ lọc</button>}
      </section>
      {status === 'loading' && <p role="status">Đang tải điểm đến…</p>}
      {status === 'error' && <p role="alert">Chưa tải được danh mục. <button onClick={retry}>Thử lại</button></p>}
      {status === 'ready' && (visible.length ? <ul className="cards">{visible.map(p =>
        <li key={p.id}><PlaceCard place={{id:p.geoapifyPlaceId || undefined,name:p.name,address:[p.area,p.city].join(', '),
            fallback:photos[p.city+'/'+p.name],price:p.price,otherPrices:p.otherPrices}}
            status={[p.category,p.interest,p.open?'Đang mở':'Đang đóng',p.costConfirmed && p.estimatedVnd!=null ? 'Dự kiến '+p.estimatedVnd.toLocaleString('vi-VN')+' ₫':null].filter(Boolean).join(' · ')}/></li>)}</ul> : <p>Không tìm thấy điểm đến phù hợp.</p>)}
  </>
}

const route = location.pathname.replace(/\/$/, '')
createRoot(document.getElementById('root')!).render(
  <Account admin={route === '/admin'} required={route === '/admin' || route === '/trips'}>
    {route === '/admin' ? <Admin /> : route === '/trips' ? <Trips /> : route === '/explore' ? <Catalog /> : <Home />}
  </Account>
)
