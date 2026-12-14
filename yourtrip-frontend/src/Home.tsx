import { useEffect, useState } from 'react'
import { Credit, region, slides } from './Region'
import { PlaceCard, type Place } from './PlaceDetails'

import './home.css'

import { Icon } from './Icon'

function Gallery() {
  const [index, setIndex] = useState(0)
  const [failed, setFailed] = useState<string[]>([])
  const available = slides.filter(item => !failed.includes(item.image))
  const slide = available[index]
  if (!slide) return <figure className="gallery"><figcaption>{region.city}, Việt Nam</figcaption></figure>
  return <figure className="gallery">
    <img src={slide.image} alt={slide.name} fetchPriority="high"
      onError={()=>{ setFailed(list => [...list, slide.image]); setIndex(0) }}/>
    <figcaption>
      <div><span aria-live="polite"><Icon name="pin"/>{slide.name}</span><Credit slide={slide}/></div>
      <button disabled={available.length < 2} aria-label="Ảnh trước" onClick={()=>setIndex((index + available.length - 1) % available.length)}><Icon name="back"/></button>
      <button disabled={available.length < 2} aria-label="Ảnh tiếp theo" onClick={()=>setIndex((index + 1) % available.length)}><Icon name="next"/></button>
    </figcaption>
  </figure>
}

function Featured() {
  const [places,setPlaces] = useState<Place[]>([])
  const [status,setStatus] = useState<'loading'|'ready'|'error'>('loading')
  const [attempt,setAttempt] = useState(0)
  useEffect(()=>{
    const controller = new AbortController()
    fetch('/api/places/highlights',{signal:controller.signal}).then(async response=>{
      if (!response.ok) throw new Error()
      const page: {places: Place[]} = await response.json()
      if (controller.signal.aborted) return
      setPlaces(page.places.slice(0,3))
      setStatus('ready')
    }).catch(()=>{
      if (!controller.signal.aborted) {
        setPlaces(region.places.slice(0,3).map(p=>({...p,price:null})))
        setStatus('error')
      }
    })
    return ()=>controller.abort()
  },[attempt])
  return <section className="featured">
    <div className="feature-heading">
      <h2>Điểm đến nổi bật</h2>
      <a href="/explore">Xem tất cả <Icon name="arrow"/></a>
    </div>
    {status === 'loading' ? <div role="status" className="spot-grid">Đang tải điểm đến…</div>
      : places.length ? <div className="spot-grid">{places.map(p =>
        <PlaceCard key={p.id ?? p.name} place={p} featured/>)}</div> : <p>Chưa có điểm đến nổi bật.</p>}
    {status === 'error' ? <p role="alert">Chưa tải được danh mục. Đang hiển thị bản lưu Geoapify và © OpenStreetMap contributors.
      <button onClick={()=>{ setStatus('loading'); setAttempt(n=>n+1) }}>Thử lại</button></p>
      : <small className="credits">Dữ liệu từ <a href="https://www.geoapify.com/">Geoapify</a> · <a href="https://www.openstreetmap.org/copyright">© OpenStreetMap contributors</a></small>}
  </section>
}

export function Home() {
  return <main className="home">
    <section className="intro">
      <div>
        <p className="kicker">Trợ lý du lịch AI</p>
        <h1>Khám phá <em>{region.city}</em></h1>
        <p className="summary">Từ phố cổ đến những bảo tàng, hãy chọn trải nghiệm bạn thích và đặt ngân sách. YourTrip lên lịch trình từng ngày để bạn dễ dàng chỉnh lại trước khi đi.</p>
        <div className="intro-links">
          <a className="create" href="/trips#ai"><Icon name="stars"/>Lên lịch chuyến đi</a>
          <a href="/explore">Khám phá điểm đến <Icon name="arrow"/></a>
        </div>
      </div>
      <Gallery/>
    </section>
    <Featured/>
    <section className="example">
      <div><p className="kicker">Lịch trình mẫu</p><h2>{region.city} · 2 ngày</h2>
        <ol>
          <li><b>Ngày 1</b> Dạo Hồ Hoàn Kiếm và phố cổ</li>
          <li><b>Ngày 2</b> Hoàng thành Thăng Long và Bảo tàng Dân tộc học Việt Nam</li>

        </ol>
      </div>
      <div><h3><Icon name="stars"/>Gợi ý lịch trình bằng AI</h3>
        <blockquote>“Mình thích tìm hiểu di sản và khám phá ẩm thực địa phương.”</blockquote>
        <p>Nhập sở thích khi tạo chuyến đi, xem trước từng ngày rồi lưu để sắp xếp lại hoạt động.</p>
        <a href="/trips#ai">Lên lịch chuyến đi <Icon name="arrow"/></a>
      </div>
    </section>
  </main>
}
