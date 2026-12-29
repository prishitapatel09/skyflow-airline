import { useSomethingIsSlow } from '../api/slowRequests'
import { isDemo } from '../demo'

/** Online only: says that this isn't a real airline, and why the first answer can be slow. */
export function DemoNotices() {
  const slow = useSomethingIsSlow()
  if (!isDemo()) return null

  return (
    <>
      <p className="demo-note">
        <strong>Student project, not a real airline.</strong> No real flights, payments or emails. Please don’t enter
        real personal details.
      </p>
      {/* Always on the page, so screen readers notice when the text appears */}
      <div role="status" className="wake-up">
        {slow && (
          <p className="notice notice-info">
            <strong>Waking up the server…</strong> It sleeps when nobody is visiting. This can take up to a minute; after
            that everything is fast.
          </p>
        )}
      </div>
    </>
  )
}
