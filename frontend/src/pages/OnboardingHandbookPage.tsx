import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { createArticle, deleteArticle, listArticles, updateArticle, type Article } from '../api/onboarding'
import { Button, Card, PageHeader } from '../components/ui'
import './Onboarding.css'

/**
 * ONB-16: the handbook new hires' questions are answered from. Each answer names the article it came from; when the
 * answer isn't here, the new hire is told to ask their contact, so a missing article shows up as questions to HR.
 */
export function OnboardingHandbookPage() {
  const [articles, setArticles] = useState<Article[] | null>(null)
  const [editing, setEditing] = useState<Article | 'new' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [removed, setRemoved] = useState<Article | null>(null)

  const load = useCallback(() => {
    listArticles()
      .then(setArticles)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the handbook'))
  }, [])

  useEffect(load, [load])

  async function remove(article: Article) {
    try {
      await deleteArticle(article.id)
      setRemoved(article)
      load()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not remove the article')
    }
  }

  async function undoRemove() {
    if (!removed) return
    try {
      await createArticle({ title: removed.title, body: removed.body })
      setRemoved(null)
      load()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not restore the article')
    }
  }

  return (
    <div className="stack">
      <PageHeader
        title="Onboarding handbook"
        description="New hires ask their questions in their portal and get answers from these articles, with the article named as the source. Write them as you would explain it to a new joiner."
        actions={<Button onClick={() => setEditing('new')}>Add an article</Button>}
      />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {removed && (
        <p className="alert alert-info" role="status">
          Removed “{removed.title}”.{' '}
          <Button size="sm" variant="ghost" onClick={() => void undoRemove()}>
            Undo
          </Button>
        </p>
      )}
      {editing && (
        <ArticleEditor
          key={editing === 'new' ? 'new' : editing.id}
          article={editing === 'new' ? null : editing}
          onSaved={() => {
            setEditing(null)
            load()
          }}
          onClose={() => setEditing(null)}
        />
      )}
      {!articles && !error && <p className="muted">Loading…</p>}
      {articles && articles.length === 0 && (
        <Card>
          <p className="muted">
            No articles yet. Start with what new hires ask most: the first day, documents to keep ready, payroll dates,
            leave and insurance.
          </p>
        </Card>
      )}
      {articles?.map((a) => (
        <Card key={a.id} className="stack">
          <div className="row" style={{ justifyContent: 'space-between', alignItems: 'flex-start' }}>
            <h2>{a.title}</h2>
            <div className="row">
              <Button size="sm" variant="secondary" onClick={() => setEditing(a)}>
                Edit
              </Button>
              <Button size="sm" variant="ghost" onClick={() => void remove(a)}>
                Remove
              </Button>
            </div>
          </div>
          <p className="onb-article-body">{a.body}</p>
          <span className="muted">
            Updated {new Date(a.updatedAt).toLocaleDateString()}
            {a.updatedBy ? ` by ${a.updatedBy}` : ''}
          </span>
        </Card>
      ))}
    </div>
  )
}

function ArticleEditor({ article, onSaved, onClose }: { article: Article | null; onSaved: () => void; onClose: () => void }) {
  const [title, setTitle] = useState(article?.title ?? '')
  const [body, setBody] = useState(article?.body ?? '')
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setSaving(true)
    setError(null)
    try {
      if (article) await updateArticle(article.id, { title, body })
      else await createArticle({ title, body })
      onSaved()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save the article')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Card>
      <form className="stack" onSubmit={onSubmit} aria-label={article ? 'Edit article' : 'New article'}>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        <label className="field">
          Title
          <input className="input" value={title} onChange={(e) => setTitle(e.target.value)} placeholder="e.g. When is salary paid?" required />
        </label>
        <label className="field">
          Article
          <textarea className="input" rows={6} value={body} onChange={(e) => setBody(e.target.value)} required />
        </label>
        <div className="row">
          <Button type="submit" disabled={saving || !title.trim() || !body.trim()}>
            Save
          </Button>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
        </div>
      </form>
    </Card>
  )
}
