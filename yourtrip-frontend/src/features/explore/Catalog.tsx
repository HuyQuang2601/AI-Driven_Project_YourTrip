import { Skeleton } from '../../shared/ui/Motion'
import { Icon } from '../../shared/ui/Icon'
import { useFavorites } from '../places/favorites'
import { matchesQuery } from './search'
import { region, Credit } from '../../shared/config/Region'
import { GeoPlaces } from './GeoPlaces'
import { useState } from 'react'
import { useDestinations } from '../places/useDestinations'
import { PlaceCard } from '../places/PlaceDetails'

export function Catalog({ returnToReview }: { returnToReview: boolean }) {
  const [local,setLocal] = useState(returnToReview)
  const [query,setQuery]=useState(()=>returnToReview?'':new URLSearchParams(location.search).get('q')??'')
  const [onlySaved,filterSaved]=useState(false)
  const filters={query,onlySaved}
  return <main className="catalog">
    <section className="coast-hero">
      <div><p className="eyebrow">Miền Bắc · Việt Nam</p>
        <h1>Khám phá {region.city}</h1></div>
      <a className="primary" href="/trips#ai">Lên lịch chuyến đi <span aria-hidden="true">→</span></a>
    </section>
    <Credit/>
    <div className="switcher">
      <button aria-pressed={!local} onClick={()=>setLocal(false)}>Khám phá {region.city}</button>
      <button aria-pressed={local} onClick={()=>setLocal(true)}>Danh mục điểm đến</button>
    </div>
    <div className="search-row">
      <label className="search-input"><Icon name="search"/>
        <input type="search" value={query} maxLength={120} aria-label="Tìm trong danh sách" placeholder="Tên hoặc địa chỉ" onChange={e=>{
          setQuery(e.target.value)
          const url=new URL(location.href)
          if(e.target.value)url.searchParams.set('q',e.target.value)
          else url.searchParams.delete('q')
          history.replaceState(null,'',url)
        }}/>
      </label>
      <button aria-pressed={onlySaved} onClick={()=>filterSaved(!onlySaved)}><Icon name="heart"/>Yêu thích</button>
    </div>
    {onlySaved && <p className="saved-note">Chỉ hiện địa điểm yêu thích đã tải trên trình duyệt này.</p>}
    {local ? <Directory {...filters}/> : <GeoPlaces {...filters}/>}
  </main>
}

function Directory({query,onlySaved}:{query:string;onlySaved:boolean}) {
  const favorites=useFavorites()
  const { places, status, retry } = useDestinations()
  const [interest, setInterest] = useState('')
  const [category, setCategory] = useState('')

  const visible = places.filter(p => matchesQuery(query,p.name,p.address??p.area) &&
    (!onlySaved || favorites.has(p.geoapifyPlaceId || "local:"+p.id)) && (!category || p.category === category) && (!interest || p.interest === interest))
  return <>
      <div className="section-title"><h2>Danh mục điểm đến</h2>
        {status === 'ready' && <span aria-live="polite">{visible.length} điểm đến</span>}</div>
      <section className="filters" aria-label="Bộ lọc">
        <label>Nhóm hoạt động<select value={category} onChange={e => setCategory(e.target.value)}>
          <option value="">Tất cả hoạt động</option>
          {[...new Set(places.map(p => p.category))].map(s => <option key={s}>{s}</option>)}
        </select></label>
        <label>Sở thích<select value={interest} onChange={e => setInterest(e.target.value)}>
          <option value="">Tất cả sở thích</option>
          {[...new Set(places.map(p => p.interest))].map(s => <option key={s}>{s}</option>)}
        </select></label>
        {(category || interest) && <button className="reset" onClick={()=>{setCategory('');setInterest('')}}>Xóa bộ lọc</button>}
      </section>
      {status === 'loading' && <Skeleton cards label="Đang tải điểm đến"/>}
      {status === 'error' && <p role="alert">Chưa tải được danh mục. <button onClick={retry}>Thử lại</button></p>}
      {status === 'ready' && (visible.length ? <ul className="cards">{visible.map(p =>
        <li key={p.id}><PlaceCard place={{id:p.geoapifyPlaceId || undefined,name:p.name,rating:p.rating,destinationId:p.id,adminImage:p.adminImage,
            travelers:p.travelers,trips:p.trips,selections:p.selections,categories:[p.category],groups:p.groups?.split(","),distanceMeters:p.distanceMeters,address:p.address || [p.area,p.city].join(', '),
            price:p.price,costKind:p.costKind,otherPrices:p.otherPrices}}
            status={[p.category,p.interest,p.open?'Đang mở':'Đang đóng',!p.price && p.costConfirmed && p.estimatedVnd!=null ? 'Dự kiến '+p.estimatedVnd.toLocaleString('vi-VN')+' ₫':null].filter(Boolean).join(' · ')}/></li>)}</ul> : <p>Không tìm thấy điểm đến phù hợp.</p>)}
  </>
}
