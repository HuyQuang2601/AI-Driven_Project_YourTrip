import {useSyncExternalStore} from 'react'

const key='yourtrip.favoritePlaces'
const event='yourtrip:favorites'
function read(){
  try {
    const ids:unknown=JSON.parse(localStorage.getItem(key) || '[]')
    if(Array.isArray(ids))return new Set<string>(ids.filter(x=>typeof x==='string'))
  }catch{ /* Storage may be disabled. */ }
  return new Set<string>()
}
let saved=read()
function subscribe(listener:()=>void){
  window.addEventListener(event,listener)
  return ()=>window.removeEventListener(event,listener)
}
window.addEventListener('storage',e=>{
  if(!e.key||e.key===key){saved=read();window.dispatchEvent(new Event(event))}
})
export function useFavorites(){
  return useSyncExternalStore(subscribe,()=>saved)
}
export function toggleFavorite(id:string){
  const next=new Set(saved)
  if(next.has(id))next.delete(id)
  else next.add(id)
  try{localStorage.setItem(key,JSON.stringify([...next]))}
  catch{return false}
  saved=next
  window.dispatchEvent(new Event(event))
  return true
}
