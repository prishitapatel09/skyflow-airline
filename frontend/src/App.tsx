import { useEffect } from 'react'
import { Link, Route, Routes, useLocation, useNavigate } from 'react-router'
import { logout } from './api/skyflow'
import { AuthProvider } from './auth/AuthProvider'
import { useAuth } from './auth/authContext'
import { withNext } from './auth/safeNext'
import { ApiStatusBadge } from './components/ApiStatusBadge'
import { DemoNotices } from './components/DemoNotices'
import { BookingRoute } from './pages/BookingRoute'
import { LoginPage } from './pages/LoginPage'
import { ManageRoute } from './pages/ManageBookingPage'
import { MyBookingsPage } from './pages/MyBookingsPage'
import { NotFoundPage } from './pages/NotFoundPage'
import { lastSearchPath } from './lastSearch'
import { SearchPage } from './pages/SearchPage'
import { SignUpPage } from './pages/SignUpPage'
import './App.css'

/**
 * The app shell: header with tabs, the page for the current URL, footer.
 *
 *   /?from=BOS&to=LAX&date=2027-01-10   search (the search lives in the URL)
 *   /book/6                             book flight 6
 *   /manage                             look up / cancel a booking
 *   /login, /signup                     accounts (?next= says where to go afterwards)
 *   /my-bookings                        bookings of the logged-in user
 *   anything else                       "page not found"
 */
function App() {
  return (
    // Everything inside can ask "who is logged in?" with useAuth()
    <AuthProvider>
      <Shell />
    </AuthProvider>
  )
}

function Shell() {
  const { pathname, search } = useLocation()
  const { user } = useAuth()
  const onSearchSide = pathname === '/' || pathname.startsWith('/book/')
  // The Search tab goes back to your latest search (not an empty form)
  const searchTabPath = pathname === '/' ? `/${search}` : lastSearchPath()

  // A new page starts at the top (React swaps the content, so the browser won't do it for us)
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [pathname])

  return (
    <div className="app">
      <DemoNotices />
      <header className="site-header">
        <div className="header-top">
          <Link to="/" className="brand">
            <span className="brand-logo" aria-hidden="true">✈</span>
            <span className="brand-name">Skyflow</span>
          </Link>
          <AccountMenu />
        </div>
        <p className="tagline">Search flights, book seats, manage your trip.</p>

        {/* Real links: middle-click / "open in new tab" work, and Back/Forward move between them */}
        <nav className="tabs" aria-label="Main">
          <TabLink to={searchTabPath} active={onSearchSide}>
            Search flights
          </TabLink>
          <TabLink to="/manage" active={pathname === '/manage'}>
            Manage booking
          </TabLink>
          {user && (
            <TabLink to="/my-bookings" active={pathname === '/my-bookings'}>
              My bookings
            </TabLink>
          )}
        </nav>
      </header>

      <main>
        <Routes>
          <Route path="/" element={<SearchPage />} />
          <Route path="/book/:flightId" element={<BookingRoute />} />
          <Route path="/manage" element={<ManageRoute />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/signup" element={<SignUpPage />} />
          <Route path="/my-bookings" element={<MyBookingsPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Routes>
      </main>

      <footer className="site-footer">
        <ApiStatusBadge />
      </footer>
    </div>
  )
}

/** Top right: "Log in / Sign up", or "Hi, Ada · Log out". */
function AccountMenu() {
  const { state, signedOut } = useAuth()
  const { pathname, search } = useLocation()
  const navigate = useNavigate()

  // Still asking the server: show nothing rather than flash "Log in" at a logged-in user
  if (state.status === 'checking') return null

  if (state.status === 'guest') {
    // After logging in, come back to this page (but not to the login/sign-up pages themselves)
    const here = pathname === '/login' || pathname === '/signup' ? '/' : pathname + search
    return (
      <div className="account-menu">
        <Link to={withNext('/login', here)} className="account-link">
          Log in
        </Link>
        <Link to={withNext('/signup', here)} className="primary-button account-signup">
          Sign up
        </Link>
      </div>
    )
  }

  async function logOut() {
    try {
      await logout() // the server tells the browser to delete the cookie
    } catch {
      // server unreachable: still log out on this screen
    }
    signedOut('logged-out')
    navigate('/')
  }

  return (
    <div className="account-menu">
      <span className="account-name">Hi, {state.user.name.split(' ')[0]}</span>
      <button type="button" className="link-button" onClick={logOut}>
        Log out
      </button>
    </div>
  )
}

function TabLink({ to, active, children }: { to: string; active: boolean; children: string }) {
  return (
    <Link to={to} className={`tab${active ? ' tab-active' : ''}`} aria-current={active ? 'page' : undefined}>
      {children}
    </Link>
  )
}

export default App
