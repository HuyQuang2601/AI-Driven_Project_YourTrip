import { toggleFavorite, useFavorites } from './favorites'
import { Icon } from '../../shared/ui/Icon'
import type { Place, Media } from './types'
import { TicketPrice, ticketLabel, verification } from './TicketPrice'
import illustrations from './illustrations.json'
import { Reviews } from './Reviews'
import { slides, Credit, region } from '../../shared/config/Region'
import { useEffect, useRef, useState } from 'react'
import './place-details.css'

const requests = new Map<string, Promise<Media | null>>()

function getMedia(id: string) {
  const pending = requests.get(id)
  if (pending) return pending
  const request = fetch('/api/places/details?id=' + encodeURIComponent(id))
    .then(async response => response.ok ? await response.json() as Media : null)
    .catch(() => null)
    .finally(() => requests.delete(id))
  requests.set(id, request)
  return request
}

function illustration(place:Place) {
  const has=(tag:string)=>place.categories?.some(c=>c.toLowerCase().startsWith(tag))
  if(has('catering.cafe') || has('cà phê'))return illustrations.coffee
  if(place.costKind==='DISH')return illustrations.food
  if(place.costKind==='ROOM')return illustrations.room
  if(place.costKind==='CINEMA')return illustrations.cinema
  if(has('entertainment.museum') || has('bảo tàng'))return illustrations.museum
  if(has('leisure.park') || has('entertainment.theme_park') || has('công viên'))return illustrations.park
}

function Picture({media, place, detail = false, onFailure}: {media?: Media | null; place: Place; detail?: boolean; onFailure:(url:string)=>void}) {
  const [failed,setFailed]=useState<string>()
  const [loaded,setLoaded]=useState<string>()
  const local=slides.find(slide=>slide.id===place.id)
  const fallback=local?.image || place.fallback || slides[0].image
  const example=media===null && !local && !place.fallback ? illustration(place):undefined
  const selected=media || example
  const url=selected?.imageUrl || (selected && 'image' in selected?selected.image:null)
  const image=url && url!==failed && /^(https?:\/\/|\/images\/)/i.test(url) ? url : null
  const showing=!!image && image===loaded
  return <>
    <div className="place-picture">
      <img key={image || 'fallback'} onLoad={()=>setLoaded(image ?? undefined)}
        alt={image && !example || local ? place.name : ''} loading={detail?'eager':'lazy'}
        decoding="async" referrerPolicy="no-referrer" src={image || fallback}
        onError={()=>{if(image){setFailed(image);if(!example)onFailure(image)}}}/>
      {(example || !showing) && !local && !place.fallback && <span>Ảnh minh họa</span>}
    </div>
    <div className="image-credit">
      {!image && !place.fallback && <Credit slide={local ?? slides[0]}/>}
      {showing && selected && <>
        <a href={selected.sourceUrl || image} target="_blank" rel="noreferrer" title={selected.title || undefined}>
          {selected.title ? (detail ? selected.title : 'Wikimedia Commons') : 'Nguồn ảnh'}</a>
        {selected.credit && <> · {selected.credit}</>}
        {selected.license && <> · {selected.licenseUrl
          ? <a href={selected.licenseUrl} target="_blank" rel="noreferrer">{selected.license}</a>
          : selected.license}</>}
        {detail && <div>Ảnh thu nhỏ, cắt theo khung trên thẻ.</div>}
      </>}
    </div>
  </>
}

function PlaceMeta({place}:{place:Place}) {
  const {distanceMeters:m,rating,trips=0,selections=0}=place
  const labels=place.groups?.map(key=>region.groups[key as keyof typeof region.groups]?.label).filter(Boolean)??[]
  const distance=m==null?'':m<1000?m+' m':(m/1000).toLocaleString('vi-VN',{maximumFractionDigits:1})+' km'
  return <div className="place-meta">
    {[labels.join(', '),distance && distance+' từ '+region.center].filter(Boolean).join(' · ')}
    <div className="place-rating">{rating
      ? <span>★ {rating.stars.toLocaleString('vi-VN',{minimumFractionDigits:1,maximumFractionDigits:1})} / 5 · {rating.reviews} đánh giá YourTrip</span>
      : <span>Chưa có đánh giá</span>}</div>
    {(place.travelers??0)>=3 && <div>Được nhiều người lựa chọn · {place.travelers} tài khoản</div>}
    {trips>0 && <small>{trips} chuyến đã lưu · {selections} lần chọn</small>}
  </div>
}

export function PlaceCard({place:original, featured = false, status, onRatingChange}: {place: Place; featured?: boolean; status?: string; onRatingChange?:(id:number,rating:Place['rating'])=>void}) {
  const [rating,updateRating]=useState<Place['rating']>()
  const [fresh,setFresh]=useState<Pick<Place,'price'|'otherPrices'>>()
  const place = {...original,...fresh,rating:rating===undefined?original.rating:rating}
  const favorites=useFavorites()
  const [storageError,setStorageError]=useState(false)
  const id=place.id || (place.destinationId ? 'local:'+place.destinationId : '')
  // A restricted fare is informative only. Never imply it applies to every visitor.
  const restricted = !place.price && place.otherPrices?.find(item=>
    ['INTERNATIONAL','CHILD','STUDENT','SENIOR'].includes(item.fareCode??''))
  const dialog = useRef<HTMLDialogElement>(null)
  const [opened,setOpened] = useState(false)
  useEffect(()=>{
    if(place.destinationId && new URLSearchParams(location.search).get('review')===String(place.destinationId)){
      dialog.current?.showModal()
      setOpened(true)
      history.replaceState(null,'',location.pathname)
    }
  },[place.destinationId])
  useEffect(()=>{
    if(!opened || !original.id) return
    const controller=new AbortController()
    fetch('/api/places/tickets?id='+encodeURIComponent(original.id),{signal:controller.signal,cache:'no-store'})
      .then(async response=>{
        if(!response.ok)return
        const result=await response.json()
        if(!controller.signal.aborted && Array.isArray(result.otherPrices))setFresh(result)
      }).catch(()=>{ /* Retain the last price delivered by the list when offline. */ })
    return ()=>controller.abort()
  },[opened,original.id])
  const [media,setMedia] = useState<Media | null>()
  const [failed,setFailed]=useState<string[]>([])
  const admin=place.adminImage?.imageUrl && !failed.includes(place.adminImage.imageUrl)?place.adminImage:null
  const card = useRef<HTMLElement>(null)
  const [visible,setVisible] = useState(featured)
  useEffect(()=>{
    if (featured || !card.current || !place.id) return
    if(!window.IntersectionObserver){setVisible(true);return}
    const observer = new IntersectionObserver(entries=>{
      if(entries.some(entry=>entry.isIntersecting)){
        setVisible(true)
        observer.disconnect()
      }
    })
    observer.observe(card.current)
    return ()=>observer.disconnect()
  },[featured,place.id])
  const load = (visible || opened) && !admin
  useEffect(()=>{
    if(!load)return
    if(!place.id){setMedia(null);return}
    let active=true
    getMedia(place.id).then(result=>{if(active)setMedia(result)})
    return ()=>{active=false}
  },[load,place.id])
  const url=media?.imageUrl || media?.image
  const picture={media:admin ?? (media===undefined?undefined:url && !failed.includes(url)?media:null),
    place,onFailure:(src:string)=>setFailed(old=>[...old,src])}
  return <article ref={card} className="place-card">
    <Picture {...picture}/>
    {id && <button type="button" className="favorite" aria-pressed={favorites.has(id)}
      aria-label={'Yêu thích '+place.name+' trên trình duyệt này'}
      title={favorites.has(id)?'Bỏ yêu thích':'Lưu trên trình duyệt này'}
      onClick={()=>setStorageError(!toggleFavorite(id))}><Icon name="heart"/></button>}
    {storageError && <p role="alert">Không thể lưu yêu thích trên trình duyệt này.</p>}
    <h3><button aria-haspopup="dialog" onClick={()=>{
      setOpened(true)
      dialog.current?.showModal()
    }}>{place.name}<span aria-hidden="true">↗</span></button></h3>
    <PlaceMeta place={place}/><p>{place.address}{status && ' · ' + status}</p>
    {restricted ? <div className="ticket">
      <strong>{ticketLabel(restricted)}</strong>
      <span>{restricted.ticketLabel}</span>
      <small>{verification(restricted)} · Chưa có giá vé tiêu chuẩn</small>
    </div> : <TicketPrice price={place.price} costKind={place.costKind}/>}
    <dialog onClick={event=>{
      if(event.target!==event.currentTarget)return
      const r=event.currentTarget.getBoundingClientRect()
      if(event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom)event.currentTarget.close()
    }} onClose={()=>{
      setOpened(false)
      if(place.destinationId && rating!==undefined)onRatingChange?.(place.destinationId,rating)
    }} className="place-dialog" ref={dialog} aria-label={place.name}>
      <button className="close-place" aria-label="Đóng" onClick={()=>dialog.current?.close()}>×</button>
      {opened && <>
        <Picture {...picture} detail/>
        <section>
          <h3>{place.name}</h3><PlaceMeta place={place}/><p>{place.address}{status && ' · ' + status}</p>
          {restricted ? <p>Chưa có giá vé tiêu chuẩn. Các vé dưới đây chỉ áp dụng cho từng đối tượng.</p>
            : <TicketPrice price={place.price} costKind={place.costKind} detail/>}
          {!!place.otherPrices?.length && <details className="other-prices" open={!!restricted}>
            <summary>Các mức giá khác ({place.otherPrices.length})</summary>
            <p>Các mức giá này chưa tính vào dự toán.</p>
            {place.otherPrices.map(item=><TicketPrice key={item.fareCode} price={item} detail/>)}
          </details>}
          {place.destinationId && <Reviews id={place.destinationId} update={updateRating}/>}
          <a className="plan-link" href="/trips#ai">Lên lịch chuyến đi</a>
        </section>
      </>}
    </dialog>
  </article>
}
