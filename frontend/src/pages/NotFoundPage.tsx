import { Link } from 'react-router'
import { usePageTitle } from '../usePageTitle'

type Props = {
  title?: string
  message?: string
}

/** Shown for unknown URLs (and links to flights that don't exist). */
export function NotFoundPage({
  title = 'Page not found',
  message = 'We couldn’t find the page you were looking for.',
}: Props) {
  usePageTitle(title)
  return (
    <section className="not-found" aria-labelledby="not-found-title">
      <p className="not-found-icon" aria-hidden="true">
        ✈︎?
      </p>
      <h2 id="not-found-title" className="page-title">
        {title}
      </h2>
      <p className="hint">{message}</p>
      <Link to="/" className="primary-button">
        Search flights
      </Link>
    </section>
  )
}
