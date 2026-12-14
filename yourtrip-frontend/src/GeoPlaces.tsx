import { region, scope } from './Region'
import { useEffect, useRef, useState } from 'react'

import { PlaceCard, type Place } from './PlaceDetails'

const groups:Record<string,string>={
  tourism:'Tham quan',catering:'Ăn uống',accommodation:'Lưu trú',entertainment:'Giải trí',
  leisure:'Vui chơi',beach:'Bãi biển',natural:'Thiên nhiên',religion:'Tôn giáo',commercial:'Mua sắm',sport:'Thể thao',
}
type Result = Place & {id: string | null; categories: string[]}
type Page={places:Result[];nextOffset:number|null}

function Results({group}:{group:string}) {
  const [places,setPlaces]=useState<Map<string,Result>>(new Map())
  const more=useRef<HTMLButtonElement>(null)
  const [next,setNext]=useState<number|null>(null)
  const [request,setRequest]=useState({offset:0})
  const [busy,setBusy]=useState(true)
  const [error,setError]=useState('')
  useEffect(()=>{
    const controller=new AbortController()
    async function load() {
      setBusy(true);setError('')
      try {
        const res=await fetch('/api/places?group='+group+'&offset='+request.offset,{signal:controller.signal})
        if(!res.ok) throw new Error((await res.json().catch(()=>({}))).message || 'Chưa tải được danh sách.')
        const page:Page=await res.json()
        if(controller.signal.aborted)return
        setPlaces(previous=>{
          const merged=new Map(previous)
          page.places.forEach((p,index)=>merged.set(p.id || 'row-'+(request.offset+index),p))
          return merged
        })
        setNext(page.nextOffset)
      } catch(e) {
        if(!controller.signal.aborted)setError(e instanceof Error?e.message:'Mất kết nối.')
      } finally {if(!controller.signal.aborted)setBusy(false)}
    }
    void load()
    return ()=>controller.abort()
  },[group,request])

  useEffect(()=>{
    if (busy || error || next===null || !more.current || !window.IntersectionObserver) return
    const observer=new IntersectionObserver(entries=>{
      if(entries.some(entry=>entry.isIntersecting)){
        observer.disconnect()
        setRequest({offset:next})
      }
    },{rootMargin:'240px'})
    observer.observe(more.current)
    return ()=>observer.disconnect()
  },[busy,error,next])

  return <><ul className="cards">{Array.from(places,([key,p])=><li className="geo-result" key={key}>
    <PlaceCard place={p}/>
  </li>)}</ul>
    {busy && <p role="status">Đang tải địa điểm…</p>}
    {error && <p role="alert">{error} <button onClick={()=>setRequest({...request})}>Thử lại</button></p>}
    {!busy && !error && <p role="status">{places.size?'Đã hiển thị '+places.size+' địa điểm.':'Chưa có kết quả trong khu vực này.'}
      {next!==null && <> <button ref={more} onClick={()=>setRequest({offset:next})}>Xem thêm địa điểm</button></>}</p>}
  </>
}

export function GeoPlaces() {
  const [group,setGroup]=useState('all')
  return <section>
    <div className="section-title"><div><h2>Địa điểm tại {region.city}</h2>
      <small>{scope} · <a href="https://www.geoapify.com/">Geoapify</a> · <a href="https://www.openstreetmap.org/copyright">© OpenStreetMap contributors</a></small></div>
      <label className="category">Loại địa điểm<select value={group} onChange={e=>setGroup(e.target.value)}>
        <option value="all">Tất cả nhóm du lịch</option>{Object.entries(groups).map(([id,name])=><option key={id} value={id}>{name}</option>)}
      </select></label></div>
    <Results key={group} group={group}/>
  </section>
}
