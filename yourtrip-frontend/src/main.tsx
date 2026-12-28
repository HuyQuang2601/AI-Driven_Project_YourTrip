import { Catalog } from './features/explore/Catalog'
import { createRoot } from 'react-dom/client'
import { Account } from './features/account/Account'
import { Trips } from './features/trips/Trips'
import './styles/style.css'
import { Home } from './features/home/Home'

import { Reveals } from './shared/ui/Motion'
import './styles/system.css'

const route = location.pathname.replace(/\/$/, '')
const returnToReview=route==='/explore' && /^\d+$/.test(new URLSearchParams(location.search).get('review')??'')
const admin = route === '/admin' || route.startsWith('/admin/')
createRoot(document.getElementById('root')!).render(
  <><Reveals/><Account admin={admin} route={route} required={returnToReview || admin || route === '/trips'}>
    {route === '/trips' ? <Trips /> : route === '/explore' ? <Catalog returnToReview={returnToReview} /> : <Home />}
  </Account></>
)
