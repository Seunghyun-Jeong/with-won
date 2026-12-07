import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './App'
import { resolveCustomerRoute } from './routes'
import './index.css'

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App addressRoute={resolveCustomerRoute(window.location.pathname, import.meta.env.BASE_URL)} />
  </React.StrictMode>,
)
