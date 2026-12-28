export function normalize(value:string){
  return value.trim().toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'').replaceAll('đ','d')
}
export function matchesQuery(query:string, name:string,address?:string){
  const value=normalize(name)
  const term=normalize(query)
  return term.split(/\s+/).every(word=>value.includes(word)) || normalize(address??'').includes(term)
}
