import type { Attachment } from './submissionDocuments'

async function withAttachmentStore<T>(
  mode: IDBTransactionMode,
  request: (store: IDBObjectStore) => IDBRequest<T>,
) {
  const database = await new Promise<IDBDatabase>((resolve, reject) => {
    const open = indexedDB.open('withwon-test-documents', 1)
    open.onupgradeneeded = () => open.result.createObjectStore('attachments')
    open.onsuccess = () => resolve(open.result)
    open.onerror = () => reject(open.error)
  })

  try {
    return await new Promise<T>((resolve, reject) => {
      const transaction = database.transaction('attachments', mode)
      const result = request(transaction.objectStore('attachments'))
      transaction.oncomplete = () => resolve(result.result)
      transaction.onabort = () => reject(transaction.error)
    })
  } finally {
    database.close()
  }
}

export async function storeAttachment(file: File): Promise<Attachment> {
  const ext = file.name.split('.').pop()?.toLowerCase()
  const isPdf = ext === 'pdf'
  const isPng = ext === 'png'
  const isJpeg = ext === 'jpg' || ext === 'jpeg'
  const limit = (isPdf ? 20 : 10) * 1024 * 1024
  if ((!isPdf && !isPng && !isJpeg) || !file.size || file.size > limit) {
    throw new Error('JPG·PNG는 10MB, PDF는 20MB 이하 파일을 선택해 주세요.')
  }

  const bytes = new Uint8Array(await file.slice(0, 8).arrayBuffer())
  const header = isPdf
    ? [37, 80, 68, 70, 45]
    : isPng
      ? [137, 80, 78, 71, 13, 10, 26, 10]
      : [255, 216, 255]
  if (!header.every((byte, index) => bytes[index] === byte)) {
    throw new Error('파일 내용을 읽을 수 없어요. 원본 사진이나 PDF를 선택해 주세요.')
  }
  const id = crypto.randomUUID()
  const blob = file.slice(0, file.size, isPdf ? 'application/pdf' : isPng ? 'image/png' : 'image/jpeg')
  try {
    await saveAttachmentBlob(id, blob)
  } catch {
    throw new Error('이 브라우저에 파일을 저장하지 못했어요. 저장 공간을 확인해 주세요.')
  }
  return { id, name: file.name, size: file.size, kind: isPdf ? 'pdf' : 'image' }
}

export function saveAttachmentBlob(id: string, blob: Blob) {
  return withAttachmentStore('readwrite', (store) => store.put(blob, id))
}

export function loadAttachment(id: string): Promise<Blob | undefined> {
  return withAttachmentStore('readonly', (store) => store.get(id))
}
