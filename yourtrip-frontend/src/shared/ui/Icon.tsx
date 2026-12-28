const paths = {
  search:'M17 17l5 5M19 10.5a8.5 8.5 0 1 1-17 0 8.5 8.5 0 0 1 17 0',
  heart:'M12 21 3.5 12.4C-1.7 6.8 5.8-.6 12 5.7 18.2-.6 25.7 6.8 20.5 12.4Z',
  photo:'M3 4h18v16H3zM3 17l6-6 4 4 3-3 5 5M16 8a1 1 0 1 1-2 0 1 1 0 1 1 2 0',
  review:'M12 2l3 6.5 7 1-5 5 1 7-6-3.5-6 3.5 1-7-5-5 7-1z',
  grid:'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  ticket:'M3 5h18v5a2 2 0 0 0 0 4v5H3v-5a2 2 0 0 0 0-4zM15 5v2m0 4v2m0 4v2',
  users:'M14 8a4 4 0 1 1-8 0 4 4 0 0 1 8 0M2 21v-1a6 5 0 0 1 6-5h4a6 5 0 0 1 6 5v1M17 5a4 4 0 0 1 0 7m2 4q3 1 3 5',
  bars:'M4 20V10m8 10V4m8 16v-7',
  side:'M3 4h18v16H3zM9 4v16',
  exit:'M10 4H4v16h6m0-8h11m-5-5 5 5-5 5',
  source:'M14 4h6v6m0-6L9 15m1-10H4v15h15v-6',
  lock:'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0v3m-4 5v2',
  unlock:'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0m-4 8v2',
  plus:'M5 12h14M12 5v14',
  menu:'M3 6h18M3 12h18M3 18h18',
  calendar:'M4 5h16v16H4z M8 3v4m8-4v4M4 10h16M8 14h2m4 0h2m-8 3h2',
  compass:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M16 8l-2.5 5.5L8 16l2.5-5.5Z',
  wallet:'M20 8H4V5l13-2v5M4 8v12h16V8m0 4h-6v4h6',
  pen:'M4 16 16 4l4 4-12 12H4zm9-9 4 4',
  user:'M16 8a4 4 0 1 1-8 0 4 4 0 0 1 8 0M4 21a8 7 0 0 1 16 0',
  arrow: 'M4 12h16m-7-7 7 7-7 7',
  pin: 'M20 10c0 5-8 12-8 12S4 15 4 10a8 8 0 1 1 16 0M15 10a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  stars: 'M10 3Q10 12 2 13Q10 14 10 22Q11 14 19 13Q11 12 10 3ZM19 2v6m-3-3h6',
  next: 'm9 5 7 7-7 7',
  back: 'm15 5-7 7 7 7',
  close: 'M5 5l14 14M5 19 19 5',
}

export function Icon({name}: {name: keyof typeof paths}) {
  return <svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none"
    stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round"><path d={paths[name]}/></svg>
}
